package com.poker.holdem.table.practice;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Saving practice hands for the bots to learn from, under {@code app.bot-learning}.
 *
 * @param recordHands whether practice hands are saved at all
 * @param retention saved hands are deleted after this long
 * @param flushInterval how often saved hands are written, in batches
 * @param maxQueued most hands waiting to be written; past it new hands are dropped (and logged)
 */
@ConfigurationProperties("app.bot-learning")
public record BotLearningProperties(Boolean recordHands, Duration retention, Duration flushInterval,
                                    Integer maxQueued) {

    public BotLearningProperties {
        recordHands = recordHands == null || recordHands;
        retention = retention == null ? Duration.ofDays(90) : retention;
        flushInterval = flushInterval == null ? Duration.ofSeconds(5) : flushInterval;
        maxQueued = maxQueued == null ? 10_000 : maxQueued;
        if (retention.isNegative() || retention.isZero() || maxQueued < 1) {
            throw new IllegalArgumentException("app.bot-learning: retention and max-queued must be positive");
        }
    }

    public static BotLearningProperties defaults() {
        return new BotLearningProperties(null, null, null, null);
    }
}
