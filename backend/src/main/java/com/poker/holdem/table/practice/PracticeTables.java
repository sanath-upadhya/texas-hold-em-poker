package com.poker.holdem.table.practice;

import com.poker.holdem.coach.PracticeHandHistory;
import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.ClusterProperties;
import com.poker.holdem.table.HandRecord;
import com.poker.holdem.table.LoggedCommand;
import com.poker.holdem.table.PublicTableProperties;
import com.poker.holdem.table.TableActor;
import com.poker.holdem.table.TablePersistence;
import com.poker.holdem.table.TableRuntimeProperties;
import com.poker.holdem.table.TableTimers;
import com.poker.holdem.table.TurnClock;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.ParameterizedBot;
import com.poker.holdem.table.bots.model.BotModel;
import com.poker.holdem.table.bots.model.BotModels;
import com.poker.holdem.table.bots.model.ModelBotPolicy;
import com.poker.holdem.table.bots.tuning.BotBrains;
import jakarta.annotation.PreDestroy;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * The practice tables on this server: one player against bots, with free practice chips. They
 * run like any table (the same {@link TableActor} and rules) but keep almost nothing: no lease,
 * no command log, no history, no chip balance. They live in this server's memory and end with it.
 * Finished hands go to {@link PracticeHandLog}, without who the person was, for the bots to learn
 * from.
 *
 * <p>{@link PracticeRoutes} records which server runs each one, so a player's requests reach it
 * from any server. A table closes when its player ends it, starts another, or sends nothing for
 * {@link PracticeProperties#idleCloseAfter()}.
 */
@Service
@EnableConfigurationProperties(PracticeProperties.class)
public class PracticeTables {

    private static final Logger log = LoggerFactory.getLogger(PracticeTables.class);

    /** Bot names, given out in turn; a bot that goes broke is replaced by one with an unused name. */
    static final List<String> BOT_NAMES = List.of("Ace", "Nova", "Rio", "Maverick", "Dot", "Lucky", "Blaze", "Pip",
            "Ziggy", "Rosa", "Duke", "Juno", "Moss", "Pixel", "Tango", "Wren");
    private static final List<Avatar> BOT_AVATARS = List.of(Avatar.SHARK, Avatar.FOX, Avatar.OWL, Avatar.BEAR,
            Avatar.PANDA, Avatar.FROG, Avatar.CAT, Avatar.PENGUIN, Avatar.ACE, Avatar.DEALER, Avatar.CHIP,
            Avatar.SPADE, Avatar.HEART, Avatar.DIAMOND, Avatar.CLUB, Avatar.CROWN);

    /** The no-clock speed, offered on practice tables only. */
    public static final String RELAXED = "relaxed";

    /**
     * What a practice table was set up with.
     *
     * @param clock the table's timing; a zero action timeout means no clock
     */
    public record Settings(long tableId, UUID userId, String name, long smallBlind, long bigBlind, int maxSeats,
                           String speed, String speedName, TableRuntimeProperties clock, long startingStack) {}

    /** A clock speed a practice table can have. */
    public record Speed(String id, String name, TableRuntimeProperties clock) {}

    /** What the player picked: blinds from a public stake level, a clock speed and the bots. */
    public record Setup(String levelId, String speed, List<BotSetup> bots) {}

    /** A bot at a table: its setup and the policy playing it. */
    private record SeatedBot(BotSetup setup, BotPolicy policy) {

        /**
         * Tuned numbers have a version above 0; the Rules numbers are version 0. A hand the model
         * played logs brain Model with the model's version.
         */
        PracticeHandLog.BotSeat forLog(int handNumber) {
            if (policy instanceof ModelBotPolicy m && m.modelFor(handNumber) instanceof BotModel model) {
                return new PracticeHandLog.BotSeat(setup.difficulty(), setup.style(), BotBrain.MODEL,
                        model.info().version());
            }
            BotParams params = policy instanceof ParameterizedBot p ? p.params() : null;
            int version = params == null ? BotParams.RULES_VERSION : params.version();
            return new PracticeHandLog.BotSeat(setup.difficulty(), setup.style(),
                    version > BotParams.RULES_VERSION ? BotBrain.TUNED : BotBrain.RULES, version);
        }
    }

    /** Saves each finished hand to the practice hand log; the rest of a hand's record is kept nowhere. */
    private final class HandSaver implements TablePersistence {
        volatile Live table;

        @Override
        public void commandApplied(long tableId, int handNumber, int sequence, LoggedCommand command) {}

        @Override
        public void handFinished(HandRecord record) {
            Live t = table;
            if (t == null) {
                return;
            }
            AppMetrics.handFinished("practice");
            try {
                Map<String, PracticeHandLog.BotSeat> bots = new HashMap<>();
                t.bots.forEach((id, bot) -> bots.put(id, bot.forLog(record.handNumber())));
                if (record.players().size() >= 2) {
                    PracticeHandLog.StoredHand stored = PracticeHandLog.stored(record, t.settings.smallBlind(),
                            t.settings.bigBlind(), t.settings.speed(), bots);
                    handLog.record(stored, record.endedAt());
                    handHistory.record(t.settings.userId(), record.endedAt(), stored);
                }
            } catch (RuntimeException e) {
                log.warn("Practice hand not logged: table={} error={}", record.tableId(), e.toString());
            }
        }

        @Override
        public void cardsShown(long tableId, int handNumber, int seat) {}
    }

    private static final class Live {
        final Settings settings;
        final TableActor actor;
        final ExecutorService thread;
        final Map<String, Avatar> avatars = new ConcurrentHashMap<>();
        /** Actor thread only: each seated bot's setup (to replace it the same way) and how it decides. */
        final Map<String, SeatedBot> bots = new HashMap<>();
        /** The person's coach (hints on their turn, a note after each move), when they turn it on. */
        final CoachSession coach;
        volatile Instant lastSeen;
        int nextBot;

        Live(Settings settings, TableActor actor, ExecutorService thread, Instant now, boolean coachOn) {
            this.settings = settings;
            this.actor = actor;
            this.thread = thread;
            this.lastSeen = now;
            this.coach = new CoachSession(settings.tableId(), settings.userId().toString(), settings.bigBlind(),
                    coachOn);
        }
    }

    private final PracticeRoutes routes;
    private final PracticeHandLog handLog;
    private final PracticeHandHistory handHistory;
    private final BotBrains brains;
    private final BotModels models;
    private final PracticeProperties props;
    private final PublicTableProperties publicTables;
    private final TableRuntimeProperties runtime;
    private final TableTimers timers;
    private final Clock clock;
    private final String nodeId;
    private final ScheduledExecutorService sweeper;
    private final SecureRandom random = new SecureRandom();
    private final Map<Long, Live> live = new ConcurrentHashMap<>();
    private final List<LongConsumer> startListeners = new CopyOnWriteArrayList<>();
    private ScheduledFuture<?> sweep;

    public PracticeTables(PracticeRoutes routes, PracticeHandLog handLog, PracticeHandHistory handHistory, BotBrains brains, BotModels models, PracticeProperties props, PublicTableProperties publicTables,
                          TableRuntimeProperties runtime, TableTimers timers, Clock clock, ClusterProperties cluster,
                          ScheduledExecutorService tableTimerExecutor) {
        this.routes = routes;
        this.handLog = handLog;
        this.handHistory = handHistory;
        this.brains = brains;
        this.models = models;
        this.props = props;
        this.publicTables = publicTables;
        this.runtime = runtime;
        this.timers = timers;
        this.clock = clock;
        this.nodeId = cluster.nodeId();
        this.sweeper = tableTimerExecutor;
    }

    /** At startup: practice tables recorded for this server died with its last run. */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        int stale = routes.deleteAllOf(nodeId);
        if (stale > 0) {
            log.info("Leftover practice tables forgotten: node={} count={}", nodeId, stale);
        }
        long every = props.sweepInterval().toMillis();
        sweep = sweeper.scheduleWithFixedDelay(this::sweepSafely, every, every, TimeUnit.MILLISECONDS);
    }

    public PracticeProperties properties() {
        return props;
    }

    /** Normal and Turbo as on public tables, then Relaxed (no clock). */
    public List<Speed> speeds() {
        List<Speed> speeds = new ArrayList<>();
        for (PublicTableProperties.Speed s : publicTables.speeds()) {
            speeds.add(new Speed(s.id(), s.name(), runtime.withClock(
                    s.actionTimeout() == null ? null : s.actionTimeout().toMillis(),
                    s.timeBank() == null ? null : s.timeBank().toMillis())));
        }
        speeds.add(new Speed(RELAXED, "Relaxed", runtime.withClock(0L, 0L)));
        return speeds;
    }

    /** The blinds a practice table can have: those of the public stake levels. */
    public List<PublicTableProperties.Level> blinds() {
        return publicTables.levels();
    }

    /** Called with each practice table this server starts (to publish its updates). */
    public void onStarted(LongConsumer listener) {
        startListeners.add(listener);
    }

    /**
     * Opens a practice table on this server for the user, with them in seat 0 and the bots after,
     * everyone on {@link PracticeProperties#startingBigBlinds()}. Replaces the user's old practice
     * table, wherever it runs. Returns the new table's id.
     *
     * @throws IllegalArgumentException if the setup isn't allowed
     */
    /** How many practice tables run on this server. */
    public int runningCount() {
        return live.size();
    }

    public long open(UUID userId, String username, Avatar avatar, Setup setup) {
        return open(userId, username, avatar, setup, false);
    }

    /** Like {@link #open(UUID, String, Avatar, Setup)}, with the coach on or off to start with. */
    public long open(UUID userId, String username, Avatar avatar, Setup setup, boolean coachOn) {
        PublicTableProperties.Level level = publicTables.levels().stream()
                .filter(l -> l.id().equals(setup.levelId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No stake level " + setup.levelId()));
        String speedId = setup.speed() == null ? publicTables.defaultSpeed().id() : setup.speed();
        Speed speed = speeds().stream().filter(s -> s.id().equals(speedId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No clock speed " + speedId));
        List<BotSetup> bots = setup.bots() == null ? List.of() : setup.bots();
        if (bots.isEmpty() || bots.size() > props.maxBots()) {
            throw new IllegalArgumentException("Pick 1 to " + props.maxBots() + " bots");
        }
        for (BotSetup bot : bots) {
            if (bot == null || bot.difficulty() == null || bot.style() < 0 || bot.style() > 100) {
                throw new IllegalArgumentException("Each bot needs a difficulty and a style from 0 to 100");
            }
            if (!bot.difficulty().available()) {
                throw new IllegalArgumentException(bot.difficulty().displayName() + " bots aren't available yet");
            }
        }

        long tableId = routes.create(userId, nodeId);
        int seats = bots.size() + 1;
        long stack = level.bigBlind() * props.startingBigBlinds();
        String name = "Practice · " + bots.size() + (bots.size() == 1 ? " bot" : " bots");
        Settings settings = new Settings(tableId, userId, name, level.smallBlind(), level.bigBlind(), seats,
                speed.id(), speed.name(), speed.clock(), stack);
        TableConfig config = new TableConfig(level.smallBlind(), level.bigBlind(), 0, seats);
        ExecutorService thread = Executors.newSingleThreadExecutor(
                Thread.ofVirtual().name("practice" + tableId).factory());
        HandSaver saver = new HandSaver();
        TableActor actor = new TableActor(tableId, new TableEngine(config), saver, timers, thread,
                clock, speed.clock(), random, null, new SecureRandom());
        Live table = new Live(settings, actor, thread, clock.instant(), coachOn);
        saver.table = table;
        // Before the listeners that publish changes, so a published change has the coach's latest.
        actor.subscribe(table.coach::observe);
        table.avatars.put(userId.toString(), avatar);
        actor.onHandEnded(ctx -> replaceBrokeBots(table, ctx));
        try {
            join(actor.call(ctx -> {
                ctx.apply(new Command.SitDown(userId.toString(), username, 0, stack));
                for (int i = 0; i < bots.size(); i++) {
                    seatNewBot(table, ctx, i + 1, bots.get(i));
                }
                return null;
            }));
        } catch (RuntimeException e) {
            thread.shutdown();
            routes.delete(tableId);
            throw e;
        }
        live.put(tableId, table);
        startListeners.forEach(l -> l.accept(tableId));
        log.info("Practice table opened: table={} node={} bots={} blinds={}/{} speed={}", tableId, nodeId,
                bots.size(), level.smallBlind(), level.bigBlind(), speed.id());
        return tableId;
    }

    /** On the actor's thread: seats a new bot with the setup, an unused name and its own avatar. */
    private void seatNewBot(Live table, TableActor.Context ctx, int seat, BotSetup setup) {
        List<String> taken = ctx.engine().view(null).seats().stream().map(TableView.SeatView::name).toList();
        int n = table.nextBot++;
        // The next name in the list (going round) that nobody at the table has.
        int pick = n % BOT_NAMES.size();
        for (int i = 0; i < BOT_NAMES.size() && taken.contains(BOT_NAMES.get(pick)); i++) {
            pick = (pick + 1) % BOT_NAMES.size();
        }
        String name = BOT_NAMES.get(pick);
        String botId = "bot-" + n;
        BotDifficulty difficulty = setup.difficulty();
        BotPolicy rules = difficulty.policy(setup.style(), () -> brains.paramsFor(difficulty));
        BotPolicy policy = new ModelBotPolicy(difficulty, rules, () -> brains.brain(difficulty), models::current,
                models.properties().maxDecisionTime(), models);
        table.avatars.put(botId, BOT_AVATARS.get(pick));
        table.bots.put(botId, new SeatedBot(setup, policy));
        table.actor.seatBot(ctx, botId, name, seat, table.settings.startingStack(), policy);
    }

    /** After a hand: a bot left with no chips stands up and a new one with the same setup sits down. */
    private void replaceBrokeBots(Live table, TableActor.Context ctx) {
        if (ctx.engine().isHandRunning()) {
            return;
        }
        for (TableView.SeatView seat : ctx.engine().view(null).seats()) {
            SeatedBot bot = table.bots.get(seat.playerId());
            if (bot != null && seat.stack() == 0) {
                table.actor.removeBot(ctx, seat.playerId());
                table.bots.remove(seat.playerId());
                table.avatars.remove(seat.playerId());
                seatNewBot(table, ctx, seat.seat(), bot.setup());
            }
        }
    }

    /** True if this server runs the practice table. */
    public boolean runs(long tableId) {
        return live.containsKey(tableId);
    }

    /**
     * The table's settings, for its player only (practice tables are private); also counts as
     * activity, keeping the table open.
     *
     * @throws NoSuchElementException if it doesn't run here or isn't the user's
     */
    public Settings settingsFor(long tableId, UUID userId) {
        Live table = table(tableId);
        if (!table.settings.userId().equals(userId)) {
            throw new NoSuchElementException("No practice table " + tableId);
        }
        table.lastSeen = clock.instant();
        return table.settings;
    }

    /** The table's settings, if it runs here. */
    public Optional<Settings> settings(long tableId) {
        return Optional.ofNullable(live.get(tableId)).map(t -> t.settings);
    }

    public Avatar avatarOf(long tableId, String playerId) {
        Live table = live.get(tableId);
        Avatar avatar = table == null ? null : table.avatars.get(playerId);
        return avatar != null ? avatar : Avatar.values()[0];
    }

    public TableView view(long tableId, UUID viewerId) {
        return join(table(tableId).actor.view(viewerId == null ? null : viewerId.toString()));
    }

    /** The coach's hint and note for the viewer, if they are the table's player. */
    public Optional<CoachSession.State> coach(long tableId, String viewerId) {
        Live table = live.get(tableId);
        if (table == null || viewerId == null || !table.settings.userId().toString().equals(viewerId)) {
            return Optional.empty();
        }
        return Optional.of(table.coach.state());
    }

    /**
     * Turns the player's coach on or off at their table (a hint at once if it's their turn), and
     * sends the table to them again with it.
     */
    public void setCoach(long tableId, UUID userId, boolean on) {
        Live table = table(tableId);
        if (!table.settings.userId().equals(userId)) {
            throw new NoSuchElementException("No practice table " + tableId);
        }
        join(table.actor.call(ctx -> {
            table.coach.setOn(on, ctx.engine().view(userId.toString()));
            table.actor.republish(ctx); // so the player's open table shows the change at once
            return null;
        }));
    }

    public TurnClock turnClock(long tableId) {
        return join(table(tableId).actor.turnClock());
    }

    public void act(long tableId, UUID userId, ActionType type, long amount) {
        submit(tableId, new Command.Act(userId.toString(), type, amount));
    }

    public void sitOut(long tableId, UUID userId) {
        submit(tableId, new Command.SitOut(userId.toString()));
    }

    public void sitIn(long tableId, UUID userId) {
        submit(tableId, new Command.SitIn(userId.toString()));
    }

    public void showCards(long tableId, UUID userId) {
        submit(tableId, new Command.ShowCards(userId.toString()));
    }

    /**
     * Between hands, refills the player's stack to the starting stack, free (and deals them back
     * in if they were sitting out).
     */
    public void rebuy(long tableId, UUID userId) {
        Live table = table(tableId);
        long starting = table.settings.startingStack();
        join(table.actor.call(ctx -> {
            String playerId = userId.toString();
            int seat = ctx.engine().seatOf(playerId);
            if (seat < 0) {
                throw new IllegalActionException("Not seated at this table");
            }
            if (ctx.engine().isInHand(playerId)) {
                throw new IllegalActionException("You can rebuy when this hand ends");
            }
            TableView.SeatView mine = ctx.engine().view(null).seats().stream().filter(s -> s.seat() == seat)
                    .findFirst().orElseThrow();
            if (mine.stack() >= starting) {
                throw new IllegalActionException("You already have at least " + starting + " chips");
            }
            ctx.apply(new Command.StandUp(playerId));
            return ctx.apply(new Command.SitDown(playerId, mine.name(), seat, starting));
        }));
    }

    /** Ends the practice table: closes it here and forgets its route. */
    public void end(long tableId) {
        Live table = live.remove(tableId);
        routes.delete(tableId);
        if (table != null) {
            stop(table);
            log.info("Practice table ended: table={} node={}", tableId, nodeId);
        }
    }

    public void subscribe(long tableId, Consumer<TableActor.Update> listener) {
        table(tableId).actor.subscribe(listener);
    }

    /**
     * Closes tables whose player has been away too long, and tables replaced by a newer one
     * (their route is gone or points elsewhere).
     */
    public void sweep() {
        Instant idleBefore = clock.instant().minus(props.idleCloseAfter());
        for (Map.Entry<Long, Live> e : List.copyOf(live.entrySet())) {
            if (e.getValue().lastSeen.isBefore(idleBefore)) {
                log.info("Practice table idle, closing: table={} node={}", e.getKey(), nodeId);
                end(e.getKey());
            }
        }
        for (Long tableId : routes.notRoutedTo(nodeId, List.copyOf(live.keySet()))) {
            Live table = live.remove(tableId);
            if (table != null) {
                stop(table);
                log.info("Practice table replaced, closing: table={} node={}", tableId, nodeId);
            }
        }
    }

    private void sweepSafely() {
        try {
            sweep();
        } catch (RuntimeException e) {
            log.warn("Practice table sweep failed: node={} error={}", nodeId, e.toString());
        }
    }

    @PreDestroy
    void closeAll() {
        if (sweep != null) {
            sweep.cancel(false);
        }
        for (Long tableId : List.copyOf(live.keySet())) {
            Live table = live.remove(tableId);
            if (table != null) {
                stop(table);
            }
        }
        try {
            routes.deleteAllOf(nodeId);
        } catch (RuntimeException e) {
            log.debug("Could not forget practice tables at shutdown: node={} error={}", nodeId, e.toString());
        }
    }

    private static void stop(Live table) {
        try {
            table.actor.close().get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.debug("Practice table did not stop cleanly: table={} error={}", table.settings.tableId(), e.toString());
        }
        table.thread.shutdown();
    }

    private void submit(long tableId, Command command) {
        join(table(tableId).actor.submit(command));
    }

    /** For tests: the table's actor. */
    TableActor actor(long tableId) {
        return table(tableId).actor;
    }

    private Live table(long tableId) {
        Live table = live.get(tableId);
        if (table == null) {
            throw new NoSuchElementException("Practice table " + tableId + " is not running here");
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
