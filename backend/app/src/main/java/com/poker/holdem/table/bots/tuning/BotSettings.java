package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.BotLearningProperties;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * What admins set for the bots: each difficulty's brain ({@code bot_brain_settings}, else
 * {@code app.bot-learning.brains}) and whether nightly tuning is paused ({@code bot_tuning_state}).
 * Cached for {@link #CACHE_FOR}, so every server follows a change within that and a table from its
 * next hand.
 */
@Service
public class BotSettings {

    static final Duration CACHE_FOR = Duration.ofSeconds(10);

    private record Snapshot(Map<BotDifficulty, BotBrain> brains, boolean paused, Instant at) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final BotLearningProperties props;
    private volatile Snapshot cached;

    public BotSettings(JdbcClient jdbc, Clock clock, BotLearningProperties props) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
    }

    public BotBrain brain(BotDifficulty d) {
        return snapshot().brains().get(d);
    }

    public boolean tuningPaused() {
        return snapshot().paused();
    }

    /** Sets a difficulty's brain. */
    public void setBrain(BotDifficulty d, BotBrain brain, UUID by) {
        jdbc.sql("""
                INSERT INTO bot_brain_settings (difficulty, brain, updated_by, updated_at) VALUES (:d, :b, :by, :at)
                ON CONFLICT (difficulty) DO UPDATE SET brain = :b, updated_by = :by, updated_at = :at""")
                .param("d", d.name()).param("b", brain.name()).param("by", by)
                .param("at", Timestamp.from(clock.instant())).update();
        cached = null;
    }

    public void setTuningPaused(boolean paused, UUID by) {
        jdbc.sql("""
                INSERT INTO bot_tuning_state (id, paused, updated_by, updated_at) VALUES (TRUE, :p, :by, :at)
                ON CONFLICT (id) DO UPDATE SET paused = :p, updated_by = :by, updated_at = :at""")
                .param("p", paused).param("by", by).param("at", Timestamp.from(clock.instant())).update();
        cached = null;
    }

    /** Drops the cache, so the next read sees the database. */
    public void forget() {
        cached = null;
    }

    private Snapshot snapshot() {
        Instant now = clock.instant();
        Snapshot s = cached;
        if (s != null && s.at().plus(CACHE_FOR).isAfter(now) && !s.at().isAfter(now)) {
            return s;
        }
        Map<BotDifficulty, BotBrain> brains = new EnumMap<>(props.brains());
        jdbc.sql("SELECT difficulty, brain FROM bot_brain_settings")
                .query((rs, n) -> Map.entry(BotDifficulty.valueOf(rs.getString(1)), BotBrain.valueOf(rs.getString(2))))
                .list().forEach(e -> brains.put(e.getKey(), e.getValue()));
        boolean paused = jdbc.sql("SELECT paused FROM bot_tuning_state").query(Boolean.class).optional()
                .orElse(false);
        s = new Snapshot(Map.copyOf(brains), paused, now);
        cached = s;
        return s;
    }
}
