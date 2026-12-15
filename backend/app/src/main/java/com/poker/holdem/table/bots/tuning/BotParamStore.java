package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.practice.BotDifficulty;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The tuned versions of each difficulty's numbers ({@code bot_param_sets}). The newest is what
 * Tuned bots play; it is cached for a few seconds, so every server picks up a new version within
 * {@link #CACHE_FOR} and a table within one hand after that.
 */
@Service
public class BotParamStore {

    static final Duration CACHE_FOR = Duration.ofSeconds(10);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Double>> NUMBERS = new TypeReference<>() {};

    /** One saved version, newest first in {@link #history}. */
    public record Version(int version, BotParams params, String source, List<BotTuner.Change> changes,
                          int handsUsed, String testResult, Integer rolledBackTo, UUID createdBy, String note,
                          Instant createdAt) {}

    private record Cached(Optional<BotParams> params, Instant at) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final Map<BotDifficulty, Cached> cache = new EnumMap<>(BotDifficulty.class);

    public BotParamStore(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The newest tuned numbers, or empty if the difficulty was never tuned. Cached briefly. */
    public Optional<BotParams> latest(BotDifficulty d) {
        Instant now = clock.instant();
        synchronized (cache) {
            Cached c = cache.get(d);
            if (c != null && c.at().plus(CACHE_FOR).isAfter(now) && !c.at().isAfter(now)) {
                return c.params();
            }
        }
        Optional<BotParams> fresh = jdbc.sql("""
                SELECT version, params::text AS params FROM bot_param_sets WHERE difficulty = :d
                ORDER BY version DESC LIMIT 1""")
                .param("d", d.name())
                .query((rs, n) -> BotParams.of(rs.getInt("version"), JSON.readValue(rs.getString("params"), NUMBERS),
                        d.rules()))
                .optional();
        synchronized (cache) {
            cache.put(d, new Cached(fresh, now));
        }
        return fresh;
    }

    /** The newest tuned numbers, or the Rules numbers if never tuned. */
    public BotParams latestOrRules(BotDifficulty d) {
        return latest(d).orElse(d.rules());
    }

    /** Every version, newest first. */
    public List<Version> history(BotDifficulty d) {
        return jdbc.sql("""
                SELECT version, params::text AS params, source, changes::text AS changes, hands_used, test_result,
                       rolled_back_to, created_by, note, created_at
                FROM bot_param_sets WHERE difficulty = :d ORDER BY version DESC""")
                .param("d", d.name())
                .query((rs, n) -> new Version(rs.getInt("version"),
                        BotParams.of(rs.getInt("version"), JSON.readValue(rs.getString("params"), NUMBERS), d.rules()),
                        rs.getString("source"),
                        List.of(JSON.readValue(rs.getString("changes"), BotTuner.Change[].class)),
                        rs.getInt("hands_used"), rs.getString("test_result"),
                        (Integer) rs.getObject("rolled_back_to"), rs.getObject("created_by", UUID.class),
                        rs.getString("note"), rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** Saves the numbers as the next version and returns it. */
    public BotParams save(BotDifficulty d, BotParams params, String source, List<BotTuner.Change> changes,
                          int handsUsed, String testResult, Integer rolledBackTo, UUID createdBy, String note) {
        int version = jdbc.sql("SELECT COALESCE(MAX(version), 0) + 1 FROM bot_param_sets WHERE difficulty = :d")
                .param("d", d.name()).query(Integer.class).single();
        jdbc.sql("""
                INSERT INTO bot_param_sets (difficulty, version, params, source, changes, hands_used, test_result,
                                            rolled_back_to, created_by, note, created_at)
                VALUES (:d, :v, CAST(:params AS jsonb), :source, CAST(:changes AS jsonb), :hands, :test,
                        :rolledBackTo, :by, :note, :at)""")
                .param("d", d.name()).param("v", version)
                .param("params", JSON.writeValueAsString(params.toMap()))
                .param("source", source)
                .param("changes", JSON.writeValueAsString(changes))
                .param("hands", handsUsed).param("test", testResult).param("rolledBackTo", rolledBackTo)
                .param("by", createdBy).param("note", note)
                .param("at", Timestamp.from(clock.instant()))
                .update();
        forget(d);
        return params.withVersion(version);
    }

    /** Records one difficulty's nightly run. */
    public void recordRun(BotDifficulty d, BotTuner.Outcome outcome, int hands, Double peopleBbPer100,
                          Integer version, String detail) {
        recordRun(d, outcome.name(), hands, peopleBbPer100, version, detail);
    }

    public void recordRun(BotDifficulty d, String outcome, int hands, Double peopleBbPer100, Integer version,
                   String detail) {
        jdbc.sql("""
                INSERT INTO bot_tuning_runs (difficulty, ran_at, outcome, hands_used, people_bb_per_100, version, detail)
                VALUES (:d, :at, :outcome, :hands, :people, :version, :detail)""")
                .param("d", d.name()).param("at", Timestamp.from(clock.instant())).param("outcome", outcome)
                .param("hands", hands).param("people", peopleBbPer100).param("version", version)
                .param("detail", detail)
                .update();
    }

    /** When tuning last ran (any difficulty), if ever. */
    public Optional<Instant> lastRunAt() {
        return jdbc.sql("SELECT MAX(ran_at) FROM bot_tuning_runs").query(Timestamp.class).optional()
                .map(Timestamp::toInstant);
    }

    /** Drops the cached version, so the next read sees the database. */
    public void forget(BotDifficulty d) {
        synchronized (cache) {
            cache.remove(d);
        }
    }
}
