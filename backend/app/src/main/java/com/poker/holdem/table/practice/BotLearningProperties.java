package com.poker.holdem.table.practice;

import com.poker.holdem.table.bots.BotBrain;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Saving practice hands for the bots to learn from, under {@code app.bot-learning}.
 *
 * @param recordHands whether practice hands are saved at all
 * @param retention saved hands are deleted after this long
 * @param flushInterval how often saved hands are written, in batches
 * @param maxQueued most hands waiting to be written; past it new hands are dropped (and logged)
 * @param brains each difficulty's brain until an admin picks one (missing: Easy Rules, others Tuned)
 */
@ConfigurationProperties("app.bot-learning")
public record BotLearningProperties(Boolean recordHands, Duration retention, Duration flushInterval,
                                    Integer maxQueued, Map<BotDifficulty, BotBrain> brains) {

    public BotLearningProperties {
        recordHands = recordHands == null || recordHands;
        retention = retention == null ? Duration.ofDays(90) : retention;
        flushInterval = flushInterval == null ? Duration.ofSeconds(5) : flushInterval;
        maxQueued = maxQueued == null ? 10_000 : maxQueued;
        Map<BotDifficulty, BotBrain> b = new EnumMap<>(BotDifficulty.class);
        b.put(BotDifficulty.EASY, BotBrain.RULES);
        b.put(BotDifficulty.MEDIUM, BotBrain.TUNED);
        b.put(BotDifficulty.HARD, BotBrain.TUNED);
        if (brains != null) {
            b.putAll(brains);
        }
        brains = Map.copyOf(b);
        if (retention.isNegative() || retention.isZero() || maxQueued < 1) {
            throw new IllegalArgumentException("app.bot-learning: retention and max-queued must be positive");
        }
    }

    public static BotLearningProperties defaults() {
        return new BotLearningProperties(null, null, null, null, null);
    }
}
