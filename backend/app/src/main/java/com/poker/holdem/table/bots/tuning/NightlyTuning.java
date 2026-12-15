package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.ClusterProperties;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.practice.BotDifficulty;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import java.sql.Timestamp;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Runs the bot tuning every night ({@code app.bot-learning.tuning.cron}, UTC; 4 AM by default):
 * reads the week's hands ({@link HandStats}), tunes each difficulty ({@link BotTuner}), saves any
 * new version ({@link BotParamStore}) and records each difficulty's outcome. One server per night
 * does it (the {@code bot-tuner} row in {@code cluster_roles}). Admins can pause it ({@link BotSettings})
 * or start a run at once ({@link #startNow}). Only one run goes at a time on all servers:
 * {@code bot_tuning_state.running_since} says one is going.
 */
@Service
@EnableConfigurationProperties(TuningProperties.class)
public class NightlyTuning {

    private static final Logger log = LoggerFactory.getLogger(NightlyTuning.class);
    static final String ROLE = "bot-tuner";
    /** The role is held this long, so the other server can't run the same night. */
    static final Duration HOLD_ROLE = Duration.ofHours(6);
    /** A run marked as going for longer than this is taken to have died with its server. */
    static final Duration STALE_RUN = Duration.ofHours(1);

    /** What happened to one difficulty. */
    public record Report(BotDifficulty difficulty, String outcome, int hands, Double peopleBbPer100,
                         Integer version, String detail) {}

    private final TuningProperties props;
    private final BotSettings settings;
    private final HandStats stats;
    private final BotParamStore store;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final String nodeId;
    private final ExecutorService pool;
    private final ExecutorService runner;
    private volatile Executor startedRuns;

    public NightlyTuning(TuningProperties props, BotSettings settings, HandStats stats, BotParamStore store, JdbcClient jdbc, Clock clock,
                         ClusterProperties cluster) {
        this.props = props;
        this.settings = settings;
        this.stats = stats;
        this.store = store;
        this.jdbc = jdbc;
        this.clock = clock;
        this.nodeId = cluster.nodeId();
        this.pool = Executors.newFixedThreadPool(props.threads(), r -> {
            Thread t = new Thread(r, "bot-tuning");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        this.runner = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "bot-tuning-run");
            t.setDaemon(true);
            return t;
        });
        this.startedRuns = runner;
    }

    public TuningProperties properties() {
        return props;
    }

    @Scheduled(cron = "${app.bot-learning.tuning.cron:0 0 4 * * *}", zone = "UTC")
    public void nightly() {
        if (!props.enabled()) {
            return;
        }
        if (settings.tuningPaused()) {
            log.info("Bot tuning paused by an admin: node={}", nodeId);
            return;
        }
        try {
            if (!claimRole()) {
                log.info("Bot tuning left to another server: node={}", nodeId);
                return;
            }
            if (!markRunning()) {
                log.info("Bot tuning skipped, a run is already going: node={}", nodeId);
                return;
            }
            try {
                runAll();
            } finally {
                markDone();
            }
        } catch (RuntimeException e) {
            log.warn("Bot tuning failed: node={} error={}", nodeId, e.toString());
        }
    }

    /**
     * Starts a tuning run in the background now, unless one is already going on some server.
     * Returns false, starting nothing, if one is.
     */
    public boolean startNow() {
        if (!markRunning()) {
            return false;
        }
        log.info("Bot tuning run started by an admin: node={}", nodeId);
        startedRuns.execute(() -> {
            try {
                runAll();
            } catch (RuntimeException e) {
                log.warn("Bot tuning failed: node={} error={}", nodeId, e.toString());
            } finally {
                markDone();
            }
        });
        return true;
    }

    /** When the run going on now started, on whichever server; empty if none is. */
    public Optional<Instant> runningSince() {
        return jdbc.sql("SELECT running_since FROM bot_tuning_state WHERE running_since > :stale")
                .param("stale", Timestamp.from(clock.instant().minus(STALE_RUN)))
                .query(Timestamp.class).optional().map(Timestamp::toInstant);
    }

    /** Marks a run as going, if none is (or the last one is stale). */
    boolean markRunning() {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.sql("""
                INSERT INTO bot_tuning_state (id, paused, updated_at) VALUES (TRUE, FALSE, :now)
                ON CONFLICT (id) DO NOTHING""").param("now", now).update();
        return jdbc.sql("""
                UPDATE bot_tuning_state SET running_since = :now, running_node = :node
                WHERE id AND (running_since IS NULL OR running_since <= :stale)""")
                .param("now", now).param("node", nodeId)
                .param("stale", Timestamp.from(clock.instant().minus(STALE_RUN))).update() == 1;
    }

    void markDone() {
        jdbc.sql("UPDATE bot_tuning_state SET running_since = NULL, running_node = NULL WHERE running_node = :node")
                .param("node", nodeId).update();
    }

    /** For tests: where {@link #startNow} runs its work (normally a background thread). */
    public void runStartedRunsOn(Executor executor) {
        this.startedRuns = executor == null ? runner : executor;
    }

    /** Takes the role for tonight if nobody holds it. */
    boolean claimRole() {
        jdbc.sql("INSERT INTO cluster_roles (role) VALUES (:r) ON CONFLICT DO NOTHING").param("r", ROLE).update();
        return jdbc.sql("""
                UPDATE cluster_roles SET owner_node = :node, expires_at = now() + :ttl * interval '1 millisecond'
                WHERE role = :r AND (owner_node IS NULL OR expires_at < now())""")
                .param("node", nodeId).param("ttl", HOLD_ROLE.toMillis()).param("r", ROLE).update() == 1;
    }

    /** Tunes every difficulty now, one after another. */
    public List<Report> runAll() {
        long started = System.nanoTime();
        HandStats.Week week = stats.since(clock.instant().minus(props.window()));
        log.info("Bot tuning started: node={} profileHands={} vpip={} foldToBet={}", nodeId, week.profile().hands(),
                round(week.profile().vpip()), round(week.profile().foldToBet()));
        Map<BotDifficulty, BotParams> current = new EnumMap<>(BotDifficulty.class);
        for (BotDifficulty d : BotDifficulty.values()) {
            store.forget(d);
            current.put(d, store.latestOrRules(d));
        }
        BotTuner tuner = new BotTuner(props.settings(), pool);
        List<Report> reports = new ArrayList<>();
        for (BotDifficulty d : BotDifficulty.values()) {
            HandStats.Result result = week.results().get(d);
            Report report;
            try {
                BotTuner.Result r = tuner.tune(new BotTuner.Input(d, current, result.hands(),
                        result.peopleBbPer100(), week.profile(), clock.millis() * 31 + d.ordinal()));
                Integer version = current.get(d).version();
                String detail = r.detail();
                if (r.outcome() == BotTuner.Outcome.CHANGED) {
                    BotParams saved = store.save(d, r.params(), "TUNING", r.changes(), result.hands(),
                            r.testResult(), null, null, null);
                    current.put(d, saved);
                    version = saved.version();
                    detail = detail + " (v" + version + "). " + r.testResult();
                }
                report = new Report(d, r.outcome().name(), result.hands(), result.peopleBbPer100(), version, detail);
            } catch (RuntimeException e) {
                log.warn("Bot tuning failed: difficulty={} error={}", d, e.toString());
                report = new Report(d, "FAILED", result.hands(), result.peopleBbPer100(), current.get(d).version(),
                        "Failed: " + e.getClass().getSimpleName());
            }
            store.recordRun(d, report.outcome(), report.hands(), report.peopleBbPer100(), report.version(),
                    report.detail());
            log.info("Bot tuning done: difficulty={} outcome={} hands={} version={} detail=\"{}\"", d,
                    report.outcome(), report.hands(), report.version(), report.detail());
            reports.add(report);
        }
        log.info("Bot tuning finished: node={} seconds={}", nodeId, (System.nanoTime() - started) / 1_000_000_000);
        return reports;
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    @PreDestroy
    void stop() {
        pool.shutdownNow();
        runner.shutdownNow();
    }
}
