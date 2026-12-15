package com.poker.holdem.admin;

import com.poker.holdem.admin.BotResponses.BotChangeResponse;
import com.poker.holdem.admin.BotResponses.BotDifficultyResponse;
import com.poker.holdem.admin.BotResponses.BotHistoryResponse;
import com.poker.holdem.admin.BotResponses.BotModelResponse;
import com.poker.holdem.admin.BotResponses.BotModelServerResponse;
import com.poker.holdem.admin.BotResponses.BotTuningResponse;
import com.poker.holdem.admin.BotResponses.BotTuningRunResponse;
import com.poker.holdem.admin.BotResponses.BotVersionResponse;
import com.poker.holdem.admin.BotResponses.BotsOverviewResponse;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotParam;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.model.ModelInfo;
import com.poker.holdem.table.bots.tuning.BotParamStore;
import com.poker.holdem.table.bots.tuning.BotSettings;
import com.poker.holdem.table.bots.tuning.BotTuner;
import com.poker.holdem.table.bots.tuning.NightlyTuning;
import com.poker.holdem.table.bots.tuning.TuningGoal;
import com.poker.holdem.table.practice.BotDifficulty;
import io.github.sanathupadhya.webbasics.ConflictException;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The admin console's Bots tab: each difficulty's brain and how it does against people, the nightly
 * tuning (pause, last run) and each difficulty's tuning history with rollback. Every change goes
 * to the activity log.
 */
@Service
public class AdminBots {

    /** How long the week's results are cached (they read every practice hand of the week). */
    static final Duration RESULTS_CACHE = Duration.ofMinutes(1);

    private record Week(Map<BotDifficulty, long[]> results, Instant at) {}

    /** A server whose model status is older than this isn't running (it writes every minute). */
    static final java.time.Duration LIVE_SERVER = java.time.Duration.ofMinutes(3);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final BotSettings settings;
    private final BotParamStore store;
    private final NightlyTuning tuning;
    private final AdminLog adminLog;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final String cron;
    private volatile Week week;

    /** For tests: drops the cached week's results. */
    void forgetWeek() {
        week = null;
    }

    public AdminBots(BotSettings settings, BotParamStore store, NightlyTuning tuning, AdminLog adminLog,
                     JdbcClient jdbc, Clock clock,
                     @Value("${app.bot-learning.tuning.cron:0 0 4 * * *}") String cron) {
        this.settings = settings;
        this.store = store;
        this.tuning = tuning;
        this.adminLog = adminLog;
        this.jdbc = jdbc;
        this.clock = clock;
        this.cron = cron;
    }

    public BotsOverviewResponse overview() {
        Map<BotDifficulty, long[]> results = weekResults();
        List<BotDifficultyResponse> difficulties = new ArrayList<>();
        for (BotDifficulty d : BotDifficulty.values()) {
            long[] r = results.get(d);
            int hands = r == null ? 0 : (int) r[0];
            Double people = hands == 0 ? null : Math.round(r[1] / 1000.0 * 100 / hands * 10) / 10.0;
            BotParamStore.Version latest = store.history(d).stream().findFirst().orElse(null);
            difficulties.add(new BotDifficultyResponse(d, d.displayName(), settings.brain(d),
                    TuningGoal.of(d).describe(), hands, people, latest == null ? 0 : latest.version(),
                    latest == null ? null : latest.createdAt()));
        }
        Instant lastRunAt = store.lastRunAt().orElse(null);
        List<BotTuningRunResponse> lastRun = lastRunAt == null ? List.of() : jdbc.sql("""
                SELECT DISTINCT ON (difficulty) difficulty, outcome, detail, version, hands_used
                FROM bot_tuning_runs ORDER BY difficulty, ran_at DESC""")
                .query((rs, n) -> new BotTuningRunResponse(BotDifficulty.valueOf(rs.getString("difficulty")),
                        rs.getString("outcome"), rs.getString("detail"), (Integer) rs.getObject("version"),
                        rs.getInt("hands_used")))
                .list().stream().sorted((a, b) -> a.difficulty().compareTo(b.difficulty())).toList();
        BotTuningResponse t = new BotTuningResponse(tuning.properties().enabled(), settings.tuningPaused(),
                schedule(cron), lastRunAt, lastRun, tuning.runningSince().orElse(null));
        List<ServerModel> servers = modelServers();
        ModelInfo newest = servers.stream().map(ServerModel::info).filter(java.util.Objects::nonNull)
                .max(java.util.Comparator.comparingInt(ModelInfo::version)).orElse(null);
        long fallbacks = servers.stream().mapToLong(m -> m.response().fallbacks24h()).sum();
        BotModelResponse model = newest == null ? null : new BotModelResponse(newest.tag(), newest.version(),
                newest.publishedAt(), newest.selfPlayHands(), newest.headsUpBbPer100(), newest.sixHandedBbPer100(),
                newest.testHands(), fallbacks);
        return new BotsOverviewResponse(difficulties, t, newest != null, model,
                servers.stream().map(ServerModel::response).toList());
    }

    private record ServerModel(BotModelServerResponse response, ModelInfo info) {}

    /** Servers that wrote their model status in the last few minutes (each writes every minute). */
    private List<ServerModel> modelServers() {
        return jdbc.sql("""
                SELECT node_id, info, loaded_at, error, error_at, fallbacks_24h FROM bot_model_nodes
                WHERE updated_at > :since ORDER BY node_id""")
                .param("since", java.sql.Timestamp.from(clock.instant().minus(LIVE_SERVER)))
                .query((rs, n) -> {
                    String json = rs.getString("info");
                    ModelInfo info = json == null ? null : JSON.readValue(json, ModelInfo.class);
                    return new ServerModel(new BotModelServerResponse(rs.getString("node_id"),
                            info == null ? null : info.version(), instant(rs.getTimestamp("loaded_at")),
                            rs.getString("error"), instant(rs.getTimestamp("error_at")), rs.getLong("fallbacks_24h")),
                            info);
                })
                .list();
    }

    private static Instant instant(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    /** Switches each listed difficulty to {@code brain}; logs one line per difficulty that changed. */
    @Transactional
    public BotsOverviewResponse setBrain(UUID adminId, List<BotDifficulty> difficulties, BotBrain brain,
                                         String reason) {
        if (brain == BotBrain.MODEL && modelServers().stream().noneMatch(m -> m.info() != null)) {
            throw new InvalidFieldException("brain", "There's no trained model yet");
        }
        settings.forget();
        for (BotDifficulty d : difficulties.stream().distinct().toList()) {
            BotBrain before = settings.brain(d);
            if (before == brain) {
                continue;
            }
            settings.setBrain(d, brain, adminId);
            adminLog.botChanged(adminId, AdminActionType.BOT_BRAIN, "%s bots: %s → %s".formatted(d.displayName(),
                    name(before), name(brain)), blankToNull(reason), clock.instant());
        }
        return overview();
    }

    @Transactional
    public BotsOverviewResponse setTuningPaused(UUID adminId, boolean paused) {
        settings.forget();
        if (settings.tuningPaused() != paused) {
            settings.setTuningPaused(paused, adminId);
            adminLog.botChanged(adminId, paused ? AdminActionType.BOT_TUNING_PAUSE : AdminActionType.BOT_TUNING_RESUME,
                    null, null, clock.instant());
        }
        return overview();
    }

    /**
     * Starts a tuning run now (in the background, about a minute). Refused while tuning is paused
     * or switched off, or while a run is already going.
     */
    @Transactional
    public BotsOverviewResponse runTuningNow(UUID adminId) {
        settings.forget();
        if (!tuning.properties().enabled()) {
            throw new ConflictException("tuning", "Tuning is switched off on the server");
        }
        if (settings.tuningPaused()) {
            throw new ConflictException("tuning", "Tuning is paused. Resume it to run it now");
        }
        if (!tuning.startNow()) {
            throw new ConflictException("tuning", "A tuning run is already going");
        }
        adminLog.botChanged(adminId, AdminActionType.BOT_TUNING_RUN, null, null, clock.instant());
        return overview();
    }

    public BotHistoryResponse history(BotDifficulty d) {
        List<BotParamStore.Version> versions = store.history(d);
        Map<UUID, String> names = new HashMap<>();
        List<BotVersionResponse> out = new ArrayList<>();
        for (int i = 0; i < versions.size(); i++) {
            BotParamStore.Version v = versions.get(i);
            String by = v.createdBy() == null ? null : names.computeIfAbsent(v.createdBy(), this::adminName);
            out.add(new BotVersionResponse(v.version(), v.source(), v.createdAt(), changes(v.changes()), v.handsUsed(),
                    v.testResult(), v.rolledBackTo(), by, v.note(), i == 0));
        }
        out.add(new BotVersionResponse(BotParams.RULES_VERSION, "RULES", null, List.of(), 0, null, null, null, null,
                versions.isEmpty()));
        return new BotHistoryResponse(d, d.displayName(), settings.brain(d), TuningGoal.of(d).describe(),
                versions.isEmpty() ? 0 : versions.getFirst().version(), out);
    }

    /**
     * Makes a new version with an older version's numbers (0 = the Rules numbers). 404 for a version
     * that doesn't exist, 409 if those numbers are in use already.
     */
    @Transactional
    public BotHistoryResponse rollback(UUID adminId, BotDifficulty d, int version, String reason) {
        List<BotParamStore.Version> versions = store.history(d);
        BotParams current = versions.isEmpty() ? d.rules() : versions.getFirst().params();
        BotParams target = version == BotParams.RULES_VERSION ? d.rules() : versions.stream()
                .filter(v -> v.version() == version).findFirst()
                .orElseThrow(() -> new NoSuchElementException("No version " + version)).params();
        if (target.sameNumbers(current)) {
            throw new ConflictException("version", "Those numbers are in use already");
        }
        List<BotTuner.Change> changes = new ArrayList<>();
        for (BotParam p : BotParam.values()) {
            if (current.has(p) && current.get(p) != target.get(p)) {
                changes.add(new BotTuner.Change(p, current.get(p), target.get(p)));
            }
        }
        BotParams saved = store.save(d, target, "ROLLBACK", changes, 0, null, version, adminId, blankToNull(reason));
        adminLog.botChanged(adminId, AdminActionType.BOT_ROLLBACK, "%s bots back to v%d's numbers (now v%d)"
                .formatted(d.displayName(), version, saved.version()), blankToNull(reason), clock.instant());
        return history(d);
    }

    private static List<BotChangeResponse> changes(List<BotTuner.Change> changes) {
        return changes.stream()
                .map(c -> new BotChangeResponse(c.param().name(), c.param().description(), c.from(), c.to()))
                .toList();
    }

    private String adminName(UUID id) {
        return jdbc.sql("SELECT CASE WHEN deleted_at IS NULL THEN username ELSE :deleted END FROM users WHERE id = :id")
                .param("deleted", AdminLog.DELETED_PLAYER).param("id", id).query(String.class).optional().orElse(null);
    }

    /** Each difficulty's [hands, people's net in big blinds x 1000] in the last 7 days, cached a minute. */
    private Map<BotDifficulty, long[]> weekResults() {
        Instant now = clock.instant();
        Week w = week;
        if (w != null && w.at().plus(RESULTS_CACHE).isAfter(now) && !w.at().isAfter(now)) {
            return w.results();
        }
        Map<BotDifficulty, long[]> results = new EnumMap<>(BotDifficulty.class);
        jdbc.sql("""
                SELECT difficulty, COUNT(*) AS hands, COALESCE(SUM(ROUND(human_net * 1000.0 / big_blind)), 0) AS net
                FROM (SELECT human_net, big_blind,
                             (SELECT MIN(s->>'difficulty') FROM jsonb_array_elements(hand->'seats') s
                              WHERE NOT (s->>'human')::boolean) AS difficulty,
                             (SELECT COUNT(DISTINCT s->>'difficulty') FROM jsonb_array_elements(hand->'seats') s
                              WHERE NOT (s->>'human')::boolean) AS kinds
                      FROM bot_hands WHERE played_at >= :since AND big_blind > 0) h
                WHERE kinds = 1
                GROUP BY difficulty""")
                .param("since", Timestamp.from(now.minus(Duration.ofDays(7))))
                .query((rs, n) -> Map.entry(rs.getString("difficulty"), new long[] {rs.getLong("hands"), rs.getLong("net")}))
                .list().forEach(e -> {
                    try {
                        results.put(BotDifficulty.valueOf(e.getKey()), e.getValue());
                    } catch (IllegalArgumentException ignored) {
                        // a difficulty that no longer exists
                    }
                });
        week = new Week(results, now);
        return results;
    }

    /** "Every night at 4:00 AM UTC" for a daily cron, else the cron itself. */
    static String schedule(String cron) {
        String[] f = cron.trim().split("\\s+");
        if (f.length == 6 && f[0].equals("0") && f[1].matches("\\d{1,2}") && f[2].matches("\\d{1,2}")
                && f[3].equals("*") && f[4].equals("*") && f[5].equals("*")) {
            int h = Integer.parseInt(f[2]);
            int m = Integer.parseInt(f[1]);
            return "Every night at %d:%02d %s UTC".formatted(h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "AM" : "PM");
        }
        return "Cron " + cron + " (UTC)";
    }

    private static String name(BotBrain brain) {
        return switch (brain) {
            case RULES -> "Rules";
            case TUNED -> "Tuned";
            case MODEL -> "Model";
        };
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
