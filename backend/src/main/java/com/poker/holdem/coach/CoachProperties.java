package com.poker.holdem.coach;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The Coach, under {@code app.coach}.
 *
 * @param savePracticeHands whether each player's practice hands are kept for them
 * @param practiceRetention a player's practice hands are deleted after this long
 * @param maxQueued most practice hands waiting to be written; past it new ones are dropped (and logged)
 */
@ConfigurationProperties("app.coach")
public record CoachProperties(Boolean savePracticeHands, Duration practiceRetention, Integer maxQueued) {

    public CoachProperties {
        savePracticeHands = savePracticeHands == null || savePracticeHands;
        practiceRetention = practiceRetention == null ? Duration.ofDays(90) : practiceRetention;
        maxQueued = maxQueued == null ? 10_000 : maxQueued;
        if (practiceRetention.isNegative() || practiceRetention.isZero() || maxQueued < 1) {
            throw new IllegalArgumentException("app.coach: practice-retention and max-queued must be positive");
        }
    }

    public static CoachProperties defaults() {
        return new CoachProperties(null, null, null);
    }
}
