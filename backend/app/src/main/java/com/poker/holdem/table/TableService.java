package com.poker.holdem.table;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.logging.GameEventLog;
import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.SeatStatus;
import com.poker.holdem.persistence.entity.TableSeatEntity;
import com.poker.holdem.persistence.entity.TableStatus;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.TableSeatRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import jakarta.annotation.PreDestroy;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The live tables on this server. Opens every open table at startup (rebuilding any hand that
 * was running), and moves chips between a player's balance and their seat when they sit down or
 * leave. Everything that touches a table runs on that table's actor thread.
 *
 * <p>Several servers share the tables: each runs only the tables whose lease it holds (see
 * {@link TableLeases}; {@link TableClaimer} claims and renews them). Every write for a table is
 * fenced by its lease, and a table whose lease was lost is dropped here at once.
 */
@Service
public class TableService {

    private static final Logger log = LoggerFactory.getLogger(TableService.class);

    private final PokerTableRepository tables;
    private final TableSeatRepository seats;
    private final UserRepository users;
    private final ChipTransactionRepository transactions;
    private final HandRepository hands;
    private final CommandLog commandLog;
    private final JpaTablePersistence persistence;
    private final TableTimers timers;
    private final BotPolicy botPolicy;
    private final TableRuntimeProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final GameEventLog gameLog;
    private final TableLeases leases;
    private final SecureRandom random = new SecureRandom();

    private record LiveTable(PokerTableEntity info, TableActor actor, ExecutorService thread) {}

    private final Map<Long, LiveTable> live = new ConcurrentHashMap<>();
    /** Settings of every table that ran here, kept after it moves (to answer a request that raced the move). */
    private final Map<Long, PokerTableEntity> infos = new ConcurrentHashMap<>();
    /** Private tables their host closed: finishing their hand, then cashing everyone out. */
    private final Map<Long, CompletableFuture<Void>> closings = new ConcurrentHashMap<>();
    /** Tables being handed to another server: finishing their hand, then closing. */
    private final Map<Long, CompletableFuture<Void>> handoffs = new ConcurrentHashMap<>();
    private final List<java.util.function.LongConsumer> startListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Avatars of seated players, so table views can show them without a query per update. */
    private final Map<String, Avatar> avatars = new ConcurrentHashMap<>();

    /** A running table's settings and how many players sit there now. */
    public record TableSummary(PokerTableEntity info, int players) {}

    public TableService(PokerTableRepository tables, TableSeatRepository seats, UserRepository users,
                        ChipTransactionRepository transactions, HandRepository hands, CommandLog commandLog,
                        JpaTablePersistence persistence, TableTimers timers, BotPolicy botPolicy,
                        TableRuntimeProperties props, Clock clock, TransactionTemplate tx, GameEventLog gameLog,
                        TableLeases leases) {
        this.tables = tables;
        this.seats = seats;
        this.users = users;
        this.transactions = transactions;
        this.hands = hands;
        this.commandLog = commandLog;
        this.persistence = persistence;
        this.timers = timers;
        this.botPolicy = botPolicy;
        this.props = props;
        this.clock = clock;
        this.tx = tx;
        this.gameLog = gameLog;
        this.leases = leases;
        leases.onLost(this::drop);
    }

    /**
     * Claims the table's lease and starts running it, rebuilding its running hand if there was
     * one. Does nothing if it already runs here.
     *
     * @throws IllegalStateException if another server holds the table
     */
    public synchronized void open(long tableId) {
        if (live.containsKey(tableId)) {
            return;
        }
        if (leases.claim(tableId).isEmpty()) {
            throw new IllegalStateException("Table " + tableId + " is run by another server");
        }
        try {
            start(tableId);
        } catch (RuntimeException e) {
            leases.release(tableId);
            throw e;
        }
        startListeners.forEach(l -> l.accept(tableId));
    }

    /** Called with each table this server starts running (to subscribe to its updates). */
    public void onStarted(java.util.function.LongConsumer listener) {
        startListeners.add(listener);
    }

    /** True if this server runs the table now (and, as far as it knows, still holds its lease). */
    public boolean runs(long tableId) {
        return live.containsKey(tableId) && leases.owns(tableId);
    }

    private void start(long tableId) {
        PokerTableEntity info = tables.findById(tableId).orElseThrow(() -> new NoSuchElementException("No table " + tableId));
        TableConfig config = new TableConfig(info.getSmallBlind(), info.getBigBlind(), info.getAnte(), info.getMaxSeats());
        TableEngine.Snapshot snapshot = tx.execute(status -> snapshotFromDatabase(tableId));
        List<LoggedCommand> handLog = commandLog.currentHand(tableId);

        ExecutorService thread = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("table-" + tableId).factory());
        TableActor actor = new TableActor(tableId, TableEngine.restore(config, snapshot), persistence, timers,
                thread, clock, clockOf(info), random, botPolicy, new SecureRandom());
        join(actor.recover(config, snapshot, handLog));
        live.put(tableId, new LiveTable(info, actor, thread));
        infos.put(tableId, info);
        gameLog.tableOpened(tableId, info.getName(), info.getSmallBlind(), info.getBigBlind(), info.getMaxSeats());
        if (!handLog.isEmpty()) {
            log.info("Table hand rebuilt from log: table={} commands={}", tableId, handLog.size());
        }
    }

    private TableEngine.Snapshot snapshotFromDatabase(long tableId) {
        List<TableSeatEntity> rows = seats.findByTableIdOrderBySeatIndex(tableId);
        rows.forEach(s -> avatars.put(s.getUser().getId().toString(), s.getUser().getAvatar()));
        List<TableEngine.SeatSnapshot> seated = rows.stream()
                .map(s -> new TableEngine.SeatSnapshot(s.getSeatIndex(), s.getUser().getId().toString(),
                        s.getUser().getUsername(), s.getStack(), s.getStatus() == SeatStatus.SITTING_OUT))
                .toList();
        HandEntity last = hands.findTopByTableIdOrderByHandNumberDesc(tableId).orElse(null);
        return new TableEngine.Snapshot(last == null ? -1 : last.getDealerSeat(),
                last == null ? 0 : last.getHandNumber(), seated);
    }

    /** Moves {@code buyIn} chips from the user's balance to a seat at the table. */
    public List<TableEvent> sitDown(long tableId, UUID userId, int seat, long buyIn) {
        LiveTable table = table(tableId);
        PokerTableEntity info = table.info();
        return join(table.actor().call(ctx -> {
            TableEngine engine = ctx.engine();
            String playerId = userId.toString();
            if (engine.seatOf(playerId) >= 0) {
                throw new IllegalActionException("Already seated at this table");
            }
            if (seat < 0 || seat >= info.getMaxSeats()) {
                throw new IllegalActionException("No seat " + seat);
            }
            if (engine.view(null).seats().stream().anyMatch(s -> s.seat() == seat)) {
                throw new IllegalActionException("Seat " + seat + " is taken");
            }
            if (buyIn < info.getMinBuyIn() || buyIn > info.getMaxBuyIn()) {
                throw new IllegalActionException(
                        "Buy-in must be between " + info.getMinBuyIn() + " and " + info.getMaxBuyIn());
            }
            String username = tx.execute(status -> {
                leases.fence(tableId);
                PokerTableEntity current = tables.findAndLockById(tableId).orElseThrow();
                if (current.getStatus() != TableStatus.OPEN) {
                    throw new IllegalActionException("This table has closed");
                }
                if (current.getCloseRequestedAt() != null) {
                    throw new IllegalActionException("This table is closing");
                }
                UserEntity user = users.findById(userId).orElseThrow(() -> new IllegalActionException("Unknown user"));
                if (user.getChipBalance() < buyIn) {
                    throw new IllegalActionException("Not enough chips: balance " + user.getChipBalance());
                }
                user.debit(buyIn);
                PokerTableEntity tableRef = tables.getReferenceById(tableId);
                transactions.save(new ChipTransactionEntity(user, ChipTransactionType.BUY_IN, -buyIn,
                        user.getChipBalance(), tableRef));
                seats.save(new TableSeatEntity(tableRef, seat, user, buyIn));
                avatars.put(playerId, user.getAvatar());
                return user.getUsername();
            });
            List<TableEvent> events = ctx.apply(new Command.SitDown(playerId, username, seat, buyIn));
            gameLog.playerSeated(tableId, seat, username, buyIn);
            return events;
        }));
    }

    /** Leaves the table between hands; the stack goes back to the user's balance. */
    public List<TableEvent> standUp(long tableId, UUID userId) {
        LiveTable table = table(tableId);
        return join(table.actor().call(ctx -> {
            String playerId = userId.toString();
            if (ctx.engine().seatOf(playerId) < 0) {
                throw new IllegalActionException("Not seated at this table");
            }
            if (ctx.engine().isInHand(playerId)) {
                throw new IllegalActionException("Can't leave until this hand ends; sit out instead");
            }
            return leave(ctx, tableId, userId);
        }));
    }

    /**
     * Takes a locked or deleted account off a table running here: sits them out and folds for them
     * when it's their turn, then once their hand is over stands them up. A locked player's stack
     * goes back to their balance; a deleted account's chips are gone, as when deleted by hand.
     * Completes with true once they no longer sit here (call again until then).
     */
    public CompletableFuture<Boolean> removeAfterHand(long tableId, UUID userId) {
        LiveTable table = live.get(tableId);
        if (table == null) {
            return CompletableFuture.completedFuture(false);
        }
        return table.actor().call(ctx -> {
            TableEngine engine = ctx.engine();
            String playerId = userId.toString();
            if (engine.seatOf(playerId) < 0) {
                return true;
            }
            if (!engine.isInHand(playerId)) {
                leave(ctx, tableId, userId);
                log.info("Player removed from table: table={} user={}", tableId, userId);
                return true;
            }
            if (!engine.view(null).seats().stream().filter(s -> playerId.equals(s.playerId()))
                    .findFirst().map(TableView.SeatView::sittingOut).orElse(true)) {
                ctx.apply(new Command.SitOut(playerId));
            }
            if (engine.playerToAct().filter(playerId::equals).isPresent()) {
                ctx.apply(new Command.Act(playerId, ActionType.FOLD, 0));
            }
            return false;
        });
    }

    /** Starts taking every locked or deleted account off the tables running here (see {@link #removeAfterHand}). */
    public void removeBarredPlayers() {
        java.util.Set<Long> running = runningTables();
        if (running.isEmpty()) {
            return;
        }
        for (Object[] row : seats.findBarredAt(running)) {
            long tableId = (Long) row[0];
            UUID userId = (UUID) row[1];
            removeAfterHand(tableId, userId).whenComplete((gone, error) -> {
                if (error != null) {
                    log.warn("Player not removed: table={} user={} error={}", tableId, userId, error.toString());
                }
            });
        }
    }

    /**
     * Starts taking players who closed the app off the tables running here: no page open for
     * {@code app.tables.stand-up-when-away} (see {@link #removeAfterHand}; their stack goes back to
     * their balance). Players with the table, lobby or any other page open keep their seat.
     */
    public void removeAwayPlayers() {
        java.time.Duration away = props.standUpWhenAway();
        java.util.Set<Long> running = runningTables();
        if (away.isZero() || away.isNegative() || running.isEmpty()) {
            return;
        }
        for (Object[] row : seats.findAwayAt(running, clock.instant().minus(away))) {
            long tableId = ((Number) row[0]).longValue();
            UUID userId = (UUID) row[1];
            removeAfterHand(tableId, userId).whenComplete((gone, error) -> {
                if (error != null) {
                    log.warn("Away player not removed: table={} user={} error={}", tableId, userId,
                            error.toString());
                }
            });
        }
    }

    /** On the actor's thread, outside a hand: the seat goes, its stack back to the balance (live accounts). */
    private List<TableEvent> leave(TableActor.Context ctx, long tableId, UUID userId) {
        String playerId = userId.toString();
        int seat = ctx.engine().seatOf(playerId);
        long stack = ctx.engine().view(null).seats().stream().filter(s -> s.seat() == seat)
                .findFirst().orElseThrow().stack();
        String username = tx.execute(status -> {
            leases.fence(tableId);
            seats.findByTableIdAndUserId(tableId, userId).ifPresent(seats::delete);
            UserEntity user = users.findById(userId).orElseThrow();
            if (stack > 0 && user.getDeletedAt() == null) {
                user.credit(stack);
                transactions.save(new ChipTransactionEntity(user, ChipTransactionType.CASH_OUT, stack,
                        user.getChipBalance(), tables.getReferenceById(tableId)));
            }
            return user.getUsername();
        });
        List<TableEvent> events = ctx.apply(new Command.StandUp(playerId));
        gameLog.playerLeft(tableId, seat, username, stack);
        return events;
    }

    public List<TableEvent> sitOut(long tableId, UUID userId) {
        return setSittingOut(tableId, userId, true);
    }

    public List<TableEvent> sitIn(long tableId, UUID userId) {
        return setSittingOut(tableId, userId, false);
    }

    private List<TableEvent> setSittingOut(long tableId, UUID userId, boolean out) {
        LiveTable table = table(tableId);
        return join(table.actor().call(ctx -> {
            String playerId = userId.toString();
            List<TableEvent> events = ctx.apply(out ? new Command.SitOut(playerId) : new Command.SitIn(playerId));
            if (!ctx.engine().isHandRunning()) {
                // During a hand the status is saved with the hand's result instead.
                tx.executeWithoutResult(status -> {
                    leases.fence(tableId);
                    seats.findByTableIdAndUserId(tableId, userId)
                            .ifPresent(s -> s.setStatus(out ? SeatStatus.SITTING_OUT : SeatStatus.ACTIVE));
                });
            }
            return events;
        }));
    }

    /** A betting action; {@code amount} is the "raise to" total for BET and RAISE. */
    public List<TableEvent> act(long tableId, UUID userId, ActionType type, long amount) {
        return join(table(tableId).actor().submit(new Command.Act(userId.toString(), type, amount)));
    }

    /** Between hands: shows the cards the player kept hidden in the hand that just ended. */
    public List<TableEvent> showCards(long tableId, UUID userId) {
        return join(table(tableId).actor().submit(new Command.ShowCards(userId.toString())));
    }

    /** Every open table (on any server), smallest blinds first, with its seated players. */
    public List<TableSummary> listTables() {
        Map<Long, Integer> players = new java.util.HashMap<>();
        for (Object[] row : seats.countByTable()) {
            players.put((Long) row[0], ((Long) row[1]).intValue());
        }
        return tables.findByStatusOrderByName(TableStatus.OPEN).stream()
                .map(t -> new TableSummary(t, players.getOrDefault(t.getId(), 0)))
                .sorted(java.util.Comparator.comparing((TableSummary t) -> t.info().getBigBlind())
                        .thenComparing(t -> t.info().getName()))
                .toList();
    }

    /**
     * Hands the table to another server between hands: the running hand plays on to its end, no
     * new one starts, then the table closes here and its lease is released for another server to
     * claim (see {@link TableClaimer}). Players keep their sockets, which don't go through the
     * table's server. The result completes once the table is closed here.
     */
    public CompletableFuture<Void> handOff(long tableId) {
        LiveTable table = live.get(tableId);
        if (table == null) {
            return CompletableFuture.completedFuture(null);
        }
        synchronized (handoffs) {
            CompletableFuture<Void> running = handoffs.get(tableId);
            if (running != null) {
                return running;
            }
            log.info("Table handoff started: table={} node={}", tableId, leases.nodeId());
            CompletableFuture<Void> done = table.actor().drain()
                    // Not on the actor's thread: closing waits for it.
                    .thenRunAsync(() -> closeHandedOff(tableId, table),
                            r -> Thread.ofVirtual().name("handoff-" + tableId).start(r));
            handoffs.put(tableId, done);
            done.whenComplete((ok, error) -> handoffs.remove(tableId, done));
            return done;
        }
    }

    private void closeHandedOff(long tableId, LiveTable table) {
        if (live.get(tableId) == table) {
            close(tableId);
            log.info("Table handed off: table={} node={}", tableId, leases.nodeId());
            AppMetrics.tableHandedOff();
        }
    }

    /**
     * Hands every table off (on shutdown): waits up to {@code wait} for running hands to finish,
     * then closes whatever is left. A table closed mid-hand is not lost either: the next server
     * replays the hand from its log.
     */
    public void handOffAll(java.time.Duration wait) {
        List<CompletableFuture<Void>> pending = live.keySet().stream().map(this::handOff).toList();
        try {
            CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new))
                    .get(wait.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            log.info("Hands still running at shutdown, their tables move mid-hand: node={} tables={}",
                    leases.nodeId(), live.keySet());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException e) {
            log.debug("A table handoff failed: node={} error={}", leases.nodeId(), e.toString());
        }
        closeAll();
    }

    /**
     * Closes a private table for good (its host asked to): the running hand plays on to its end,
     * no new one starts, then every player's stack goes back to their balance, the table is marked
     * closed and stops here. The result completes once it has stopped. If this server stops first,
     * the next one to run the table does it again.
     */
    public CompletableFuture<Void> closeAfterHand(long tableId) {
        LiveTable table = live.get(tableId);
        if (table == null) {
            return CompletableFuture.completedFuture(null);
        }
        synchronized (closings) {
            CompletableFuture<Void> running = closings.get(tableId);
            if (running != null) {
                return running;
            }
            log.info("Table closing after the hand: table={} node={}", tableId, leases.nodeId());
            CompletableFuture<Void> done = table.actor().drain()
                    .thenCompose(ignored -> table.actor().call(ctx -> {
                        cashOutEveryone(ctx, tableId);
                        return null;
                    }))
                    // Not on the actor's thread: closing waits for it.
                    .thenRunAsync(() -> {
                        if (live.get(tableId) == table) {
                            close(tableId);
                        }
                    }, r -> Thread.ofVirtual().name("closing-" + tableId).start(r));
            closings.put(tableId, done);
            done.whenComplete((ok, error) -> {
                closings.remove(tableId, done);
                if (error != null) {
                    log.warn("Table did not close: table={} error={}", tableId, error.toString());
                }
            });
            return done;
        }
    }

    /** On the actor's thread, between hands: every stack back to its player's balance, table closed. */
    private void cashOutEveryone(TableActor.Context ctx, long tableId) {
        List<TableView.SeatView> seated = ctx.engine().view(null).seats();
        tx.executeWithoutResult(status -> {
            leases.fence(tableId);
            for (TableView.SeatView seat : seated) {
                UUID userId = UUID.fromString(seat.playerId());
                seats.findByTableIdAndUserId(tableId, userId).ifPresent(seats::delete);
                if (seat.stack() > 0) {
                    UserEntity user = users.findById(userId).orElseThrow();
                    user.credit(seat.stack());
                    transactions.save(new ChipTransactionEntity(user, ChipTransactionType.CASH_OUT, seat.stack(),
                            user.getChipBalance(), tables.getReferenceById(tableId)));
                }
            }
            PokerTableEntity info = tables.findById(tableId).orElseThrow();
            info.setStatus(TableStatus.CLOSED);
        });
        for (TableView.SeatView seat : seated) {
            ctx.apply(new Command.StandUp(seat.playerId()));
            gameLog.playerLeft(tableId, seat.seat(), seat.name(), seat.stack());
        }
        log.info("Table cashed out and closed: table={} players={}", tableId, seated.size());
    }

    /** Running tables not already being handed off, fewest seated players first. */
    public List<Long> quietestTables() {
        return live.entrySet().stream()
                .filter(e -> !handoffs.containsKey(e.getKey()))
                .map(e -> Map.entry(e.getKey(), playersAt(e.getValue())))
                .sorted(Map.Entry.<Long, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey)
                .toList();
    }

    /** How many tables are being handed off right now. */
    public int handoffsInProgress() {
        return handoffs.size();
    }

    private static int playersAt(LiveTable table) {
        try {
            return table.actor().view(null).get(2, java.util.concurrent.TimeUnit.SECONDS).seats().size();
        } catch (Exception e) {
            return Integer.MAX_VALUE;
        }
    }

    /** Ids of the tables running on this server. */
    public java.util.Set<Long> runningTables() {
        return java.util.Set.copyOf(live.keySet());
    }

    /** The table's settings, if it runs (or ran) on this server. */
    /** The table's timing: the server's settings with the table's own clock. */
    public TableRuntimeProperties clockOf(PokerTableEntity info) {
        return props.withClock(info.getActionTimeoutMs(), info.getTimeBankMs());
    }

    public PokerTableEntity info(long tableId) {
        PokerTableEntity info = infos.get(tableId);
        return info != null ? info : table(tableId).info();
    }

    /** The avatar of a seated player (by player id), or the first preset if unknown. */
    public Avatar avatarOf(String playerId) {
        return avatars.getOrDefault(playerId, Avatar.values()[0]);
    }

    public TableView view(long tableId, UUID viewerId) {
        return join(table(tableId).actor().view(viewerId == null ? null : viewerId.toString()));
    }

    /** The action clock of whoever is to act at this table now. */
    public TurnClock turnClock(long tableId) {
        return join(table(tableId).actor().turnClock());
    }

    public void subscribe(long tableId, Consumer<TableActor.Update> listener) {
        table(tableId).actor().subscribe(listener);
    }

    public void unsubscribe(long tableId, Consumer<TableActor.Update> listener) {
        table(tableId).actor().unsubscribe(listener);
    }

    /**
     * Stops running a table on this server and releases its lease, so another server can take it
     * at once. Seats and any running hand stay saved, and the next owner carries on from them.
     */
    public synchronized void close(long tableId) {
        LiveTable table = live.remove(tableId);
        if (table != null) {
            try {
                join(table.actor().close());
            } catch (NoSuchElementException alreadyClosed) {
                // Nothing left to stop.
            }
            table.thread().shutdown();
            gameLog.tableClosed(tableId);
        }
        leases.release(tableId);
    }

    /** The lease was lost: stop the table here without writing anything. */
    private synchronized void drop(long tableId) {
        LiveTable table = live.remove(tableId);
        if (table == null) {
            return;
        }
        try {
            table.actor().close().get(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Table did not stop cleanly: table={} error={}", tableId, e.toString());
        }
        table.thread().shutdown();
        log.warn("Table dropped, another server runs it now: table={} node={}", tableId, leases.nodeId());
    }

    @PreDestroy
    void closeAll() {
        for (Long id : List.copyOf(live.keySet())) {
            try {
                close(id);
            } catch (RuntimeException e) {
                log.warn("Could not close table: table={} error={}", id, e.toString());
            }
        }
    }

    TableActor actor(long tableId) {
        return table(tableId).actor();
    }

    private LiveTable table(long tableId) {
        LiveTable table = live.get(tableId);
        if (table == null) {
            throw new NoSuchElementException("Table " + tableId + " is not running");
        }
        return table;
    }

    /** Waits for the actor and rethrows what it threw (e.g. {@link IllegalActionException}). */
    private static <T> T join(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }
            throw e;
        }
    }
}
