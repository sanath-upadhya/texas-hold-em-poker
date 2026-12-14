package com.poker.holdem.table;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.Command.Act;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.Command.Timeout;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs one live table. Every change goes through a mailbox and is handled one at a time, so the
 * {@link TableEngine} inside never needs locks.
 *
 * <p>For each command the actor applies it to the engine, saves it (the hand log, or the hand
 * history when a hand ends) through {@link TablePersistence}, then tells listeners. It also runs
 * the table's clocks: the action clock with each player's time bank, the pause before the next
 * hand, and the bots' thinking time. Timers never touch the engine directly; they post to the
 * mailbox, and a timer that is no longer current (the player already acted) does nothing.
 */
public final class TableActor {

    private static final Logger log = LoggerFactory.getLogger(TableActor.class);

    /** What a task running on the actor's thread may use. */
    public interface Context {
        TableEngine engine();

        /** Applies a command as if it had been submitted. */
        List<TableEvent> apply(Command command);
    }

    /**
     * Events from one command, for one table, with the table as everyone may see it and as each
     * seated player sees it (their own hole cards). Views are taken right after the command.
     */
    public record Update(long tableId, List<TableEvent> events, TableView publicView,
                         Map<String, TableView> playerViews, TurnClock clock) {

        /** The view for this viewer: their own if seated, otherwise the public one. */
        public TableView viewFor(String viewerId) {
            return viewerId == null ? publicView : playerViews.getOrDefault(viewerId, publicView);
        }
    }

    private final long tableId;
    private TableEngine engine;
    private final TablePersistence persistence;
    private final TableTimers timers;
    private final Executor mailbox;
    private final Clock clock;
    private final TableRuntimeProperties props;
    private final Random shuffleRandom;
    private final BotPolicy botPolicy;
    private final Random botRandom;
    private final List<Consumer<Update>> listeners = new CopyOnWriteArrayList<>();
    private final Context context = new Context() {
        @Override
        public TableEngine engine() {
            return engine;
        }

        @Override
        public List<TableEvent> apply(Command command) {
            return handle(command);
        }
    };

    // Everything below is only touched on the actor's thread.
    /** Each bot seated here with how it decides. */
    private final Map<String, BotPolicy> bots = new HashMap<>();
    /** Called on the actor's thread after each hand ends (see {@link #onHandEnded}). */
    private volatile Consumer<Context> handEndedHook;
    private final Map<String, Duration> timeBanks = new HashMap<>();
    /** Turns in a row each person's clock ran out; reset when they act or come back. */
    private final Map<String, Integer> missedTurns = new HashMap<>();
    private boolean replaying;
    private boolean closed;
    /** Set by {@link #drain}: finish the running hand, start no new one. */
    private CompletableFuture<Void> drained;
    private HandRecorder recorder;
    private int logSequence;
    private TableTimers.Scheduled turnTimer;
    private TableTimers.Scheduled nextHandTimer;
    private int turnToken;
    private String turnPlayer;
    private Instant turnStartedAt;

    public TableActor(long tableId, TableEngine engine, TablePersistence persistence, TableTimers timers,
                      Executor mailbox, Clock clock, TableRuntimeProperties props, Random shuffleRandom,
                      BotPolicy botPolicy, Random botRandom) {
        this.tableId = tableId;
        this.engine = engine;
        this.persistence = persistence;
        this.timers = timers;
        this.mailbox = mailbox;
        this.clock = clock;
        this.props = props;
        this.shuffleRandom = shuffleRandom;
        this.botPolicy = botPolicy;
        this.botRandom = botRandom;
    }

    public long tableId() {
        return tableId;
    }

    /**
     * Rebuilds the table after a restart: restores {@code snapshot} (the table between hands) or,
     * if a hand was running, the snapshot saved at its start, then replays the hand's logged
     * commands without saving or broadcasting them again. Clocks restart from a full action
     * timeout for whoever is to act.
     */
    public CompletableFuture<Void> recover(TableConfig config, TableEngine.Snapshot snapshot, List<LoggedCommand> handLog) {
        return call(ctx -> {
            boolean handInLog = !handLog.isEmpty() && handLog.getFirst().startsHand();
            engine = TableEngine.restore(config, handInLog ? handLog.getFirst().snapshot() : snapshot);
            replaying = true;
            try {
                if (handInLog) {
                    for (LoggedCommand entry : handLog) {
                        handle(entry.toCommand());
                    }
                    logSequence = handLog.size() - 1;
                }
            } finally {
                replaying = false;
            }
            if (engine.isHandRunning()) {
                engine.playerToAct().ifPresent(p -> scheduleTurn(p));
            } else {
                maybeScheduleNextHand();
            }
            return null;
        });
    }

    /**
     * Runs {@code work} on the actor's thread, after everything already queued. Fails with
     * {@link java.util.NoSuchElementException} once the table is closed, including when the
     * table's thread has already stopped (a caller that found the table just before a handoff
     * closed it).
     */
    public <T> CompletableFuture<T> call(Function<Context, T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        long queuedAt = System.nanoTime();
        try {
            mailbox.execute(() -> {
                AppMetrics.tableWait(Duration.ofNanos(System.nanoTime() - queuedAt));
                if (closed) {
                    // Same as a table that isn't running here: the caller asks the table's new server.
                    result.completeExceptionally(closedError());
                    return;
                }
                try {
                    result.complete(work.apply(context));
                } catch (Throwable t) {
                    result.completeExceptionally(t);
                }
            });
        } catch (RejectedExecutionException stopped) {
            result.completeExceptionally(closedError());
        }
        return result;
    }

    private java.util.NoSuchElementException closedError() {
        return new java.util.NoSuchElementException("Table " + tableId + " is closed");
    }

    public CompletableFuture<List<TableEvent>> submit(Command command) {
        return call(ctx -> ctx.apply(command));
    }

    /** Seats a bot. Its moves come from the table's default {@link BotPolicy}. */
    public CompletableFuture<List<TableEvent>> addBot(String botId, String name, int seat, long stack) {
        return addBot(botId, name, seat, stack, botPolicy);
    }

    /** Seats a bot whose moves come from {@code policy}. */
    public CompletableFuture<List<TableEvent>> addBot(String botId, String name, int seat, long stack,
                                                      BotPolicy policy) {
        return call(ctx -> seatBot(ctx, botId, name, seat, stack, policy));
    }

    /** On the actor's thread: seats a bot (for {@link #onHandEnded} hooks replacing bots). */
    public List<TableEvent> seatBot(Context ctx, String botId, String name, int seat, long stack, BotPolicy policy) {
        bots.put(botId, policy);
        try {
            return ctx.apply(new Command.SitDown(botId, name, seat, stack));
        } catch (RuntimeException e) {
            bots.remove(botId);
            throw e;
        }
    }

    /** On the actor's thread: stands a bot up between hands and forgets it. */
    public List<TableEvent> removeBot(Context ctx, String botId) {
        List<TableEvent> events = ctx.apply(new Command.StandUp(botId));
        bots.remove(botId);
        return events;
    }

    /**
     * Runs {@code hook} on the actor's thread after every hand, once listeners have the hand's
     * last update and before the next hand starts. It may apply commands (seat a new bot, say).
     */
    public void onHandEnded(Consumer<Context> hook) {
        this.handEndedHook = hook;
    }

    public CompletableFuture<TableView> view(String viewerId) {
        return call(ctx -> engine.view(viewerId));
    }

    /** The action clock of whoever is to act now. */
    public CompletableFuture<TurnClock> turnClock() {
        return call(ctx -> currentClock());
    }

    public void subscribe(Consumer<Update> listener) {
        listeners.add(listener);
    }

    public void unsubscribe(Consumer<Update> listener) {
        listeners.remove(listener);
    }

    /**
     * Gets the table ready to move to another server: the running hand plays on to its end, but
     * no new hand starts. The result completes once no hand is running (at once if none is), and
     * fails if the table is closed first.
     */
    public CompletableFuture<Void> drain() {
        return call(ctx -> {
            if (drained == null) {
                drained = new CompletableFuture<>();
                cancelNextHandTimer();
                if (!engine.isHandRunning()) {
                    drained.complete(null);
                }
            }
            return drained;
        }).thenCompose(f -> f);
    }

    /** Stops the clocks. Anything queued afterwards fails. */
    public CompletableFuture<Void> close() {
        return call(ctx -> {
            cancelTurnTimer();
            cancelNextHandTimer();
            closed = true;
            if (drained != null) {
                drained.completeExceptionally(new java.util.NoSuchElementException("Table " + tableId + " is closed"));
            }
            return null;
        });
    }

    private void cancelNextHandTimer() {
        if (nextHandTimer != null) {
            nextHandTimer.cancel();
            nextHandTimer = null;
        }
    }

    // ---------------------------------------------------------------------------------------

    private List<TableEvent> handle(Command command) {
        switch (command) {
            case Act a -> missedTurns.remove(a.playerId());
            case Command.SitIn c -> missedTurns.remove(c.playerId());
            case Command.StandUp c -> missedTurns.remove(c.playerId());
            default -> { }
        }
        boolean wasRunning = engine.isHandRunning();
        TableEngine.Snapshot before = command instanceof StartHand && !wasRunning ? engine.snapshot() : null;
        List<TableEvent> events = engine.apply(command); // throws IllegalActionException: nothing changed
        record(command, before, wasRunning, events);
        if (!replaying) {
            afterEvents(command, events);
        }
        return events;
    }

    private void record(Command command, TableEngine.Snapshot before, boolean wasRunning, List<TableEvent> events) {
        if (command instanceof StartHand start) {
            recorder = new HandRecorder(tableId, before, clock.instant());
            logSequence = 0;
            if (!replaying) {
                persistence.commandApplied(tableId, engine.handNumber(), 0, LoggedCommand.startHand(start, before));
            }
        } else if (!wasRunning) {
            if (command instanceof Command.ShowCards show && !replaying) {
                persistence.cardsShown(tableId, engine.handNumber(), engine.seatOf(show.playerId()));
            }
            return;
        }
        events.forEach(recorder::on);
        if (engine.isHandRunning()) {
            if (!(command instanceof StartHand)) {
                logSequence++;
                if (!replaying) {
                    persistence.commandApplied(tableId, engine.handNumber(), logSequence, LoggedCommand.of(command));
                }
            }
        } else if (recorder.isFinished()) {
            HandRecord finished = recorder.finish(clock.instant(), engine.snapshot());
            recorder = null;
            if (!replaying) {
                persistence.handFinished(finished);
            }
        }
    }

    /**
     * On the actor's thread (from {@link #call}): sends listeners the table as it is now, with no
     * events, for a change outside the game that its views don't show (such as a practice coach
     * turned on).
     */
    public void republish(Context ctx) {
        tellListeners(List.of());
    }

    private void tellListeners(List<TableEvent> events) {
        Map<String, TableView> playerViews = new HashMap<>();
        for (TableView.SeatView seat : engine.view(null).seats()) {
            playerViews.put(seat.playerId(), engine.view(seat.playerId()));
        }
        Update update = new Update(tableId, List.copyOf(events), engine.view(null), Map.copyOf(playerViews),
                currentClock());
        for (Consumer<Update> listener : listeners) {
            try {
                listener.accept(update);
            } catch (RuntimeException e) {
                log.warn("Table listener failed: table={} error={}", tableId, e.toString());
            }
        }
    }

    private void afterEvents(Command command, List<TableEvent> events) {
        // Clocks first, so the update carries the new turn's clock.
        for (TableEvent event : events) {
            switch (event) {
                case TableEvent.ActionTaken e -> spendTimeBank(command);
                case TableEvent.ActionRequired e -> engine.playerToAct().ifPresent(this::scheduleTurn);
                default -> { }
            }
        }
        if (!engine.isHandRunning()) {
            cancelTurnTimer();
            turnPlayer = null;
            maybeScheduleNextHand();
        }
        tellListeners(events);
        if (drained != null && !engine.isHandRunning()) {
            drained.complete(null);
        }
        if (handEndedHook != null && events.stream().anyMatch(e -> e instanceof TableEvent.HandEnded)) {
            // Queued, so it runs after this command and its update, not in the middle of them.
            call(ctx -> {
                handEndedHook.accept(ctx);
                return null;
            }).exceptionally(e -> {
                log.warn("After-hand work failed: table={} error={}", tableId, e.toString());
                return null;
            });
        }
    }

    private TurnClock currentClock() {
        if (turnPlayer == null || bots.containsKey(turnPlayer) || !engine.isHandRunning() || noClock()) {
            return TurnClock.NONE;
        }
        return new TurnClock(engine.seatOf(turnPlayer), turnStartedAt, props.actionTimeout(), timeBank(turnPlayer));
    }

    // ---------------------------------------------------------------------------------------
    // Clocks
    // ---------------------------------------------------------------------------------------

    private void scheduleTurn(String playerId) {
        cancelTurnTimer();
        int token = ++turnToken;
        int handNumber = engine.handNumber();
        turnPlayer = playerId;
        turnStartedAt = clock.instant();
        if (bots.containsKey(playerId)) {
            turnTimer = timers.schedule(props.botThinkTime(), () -> onTimer(token, handNumber, () -> playBot(playerId)));
        } else if (!noClock()) {
            Duration allowed = props.actionTimeout().plus(timeBank(playerId));
            turnTimer = timers.schedule(allowed, () -> onTimer(token, handNumber, () -> {
                timeBanks.put(playerId, Duration.ZERO);
                turnPlayer = null;
                AppMetrics.actionTimeout();
                sitOutIfAway(playerId);
                handle(new Timeout(playerId));
            }));
        }
    }

    /**
     * After {@code sit-out-after-missed-turns} timeouts in a row the person is sat out, like
     * pressing Sit out: they're still checked or folded this hand, then not dealt in until they
     * come back. Before the timeout, so it's logged within the hand and saved with its end.
     */
    private void sitOutIfAway(String playerId) {
        int missed = missedTurns.merge(playerId, 1, Integer::sum);
        int limit = props.sitOutAfterMissedTurns();
        if (limit <= 0 || missed < limit || isSittingOut(playerId)) {
            return;
        }
        log.info("Player sat out after missed turns: table={} player={} missed={}", tableId, playerId, missed);
        handle(new Command.SitOut(playerId));
    }

    private boolean isSittingOut(String playerId) {
        return engine.view(null).seats().stream().filter(s -> playerId.equals(s.playerId()))
                .findFirst().map(TableView.SeatView::sittingOut).orElse(true);
    }

    /** Runs a timer's work on the actor thread, unless the turn it was set for is over. */
    private void onTimer(int token, int handNumber, Runnable work) {
        call(ctx -> {
            if (token == turnToken && handNumber == engine.handNumber() && engine.isHandRunning()) {
                work.run();
            }
            return null;
        }).exceptionally(e -> {
            log.warn("Table timer failed: table={} error={}", tableId, e.toString());
            return null;
        });
    }

    /** A zero action timeout: people take as long as they like (Relaxed practice tables). */
    private boolean noClock() {
        return props.actionTimeout().isZero();
    }

    private void playBot(String botId) {
        LegalActions legal = engine.legalActions(botId).orElseThrow();
        BotPolicy.Move move = bots.get(botId).decide(engine.view(botId), legal, botRandom);
        try {
            handle(new Act(botId, move.type(), move.amount()));
        } catch (IllegalActionException e) {
            log.warn("Bot move refused, checking or folding: table={} bot={} move={} reason={}",
                    tableId, botId, move, e.getMessage());
            handle(new Act(botId, legal.canCheck() ? ActionType.CHECK : ActionType.FOLD, 0));
        }
    }

    private Duration timeBank(String playerId) {
        return timeBanks.getOrDefault(playerId, props.timeBank());
    }

    /** A person who acted after the action timeout ran out pays the extra time from their bank. */
    private void spendTimeBank(Command command) {
        if (!(command instanceof Act act) || turnPlayer == null || !turnPlayer.equals(act.playerId())) {
            return;
        }
        if (!bots.containsKey(act.playerId()) && !noClock()) {
            Duration over = Duration.between(turnStartedAt, clock.instant()).minus(props.actionTimeout());
            if (over.isPositive()) {
                Duration left = timeBank(act.playerId()).minus(over);
                timeBanks.put(act.playerId(), left.isNegative() ? Duration.ZERO : left);
            }
        }
        turnPlayer = null;
    }

    private void cancelTurnTimer() {
        if (turnTimer != null) {
            turnTimer.cancel();
            turnTimer = null;
        }
    }

    private void maybeScheduleNextHand() {
        if (drained != null || nextHandTimer != null || engine.isHandRunning() || engine.playersReadyForHand() < 2) {
            return;
        }
        nextHandTimer = timers.schedule(props.nextHandDelay(), () -> call(ctx -> {
            nextHandTimer = null;
            if (drained == null && !engine.isHandRunning() && engine.playersReadyForHand() >= 2) {
                handle(new StartHand(shuffledDeck()));
            }
            return null;
        }).exceptionally(e -> {
            log.warn("Could not start the next hand: table={} error={}", tableId, e.toString());
            return null;
        }));
    }

    private List<Card> shuffledDeck() {
        Deck deck = new Deck();
        deck.shuffle(shuffleRandom);
        List<Card> cards = new ArrayList<>(Deck.SIZE);
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        return cards;
    }
}
