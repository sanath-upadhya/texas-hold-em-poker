package com.poker.holdem.table.practice;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Practice tables, under {@code app.practice}.
 *
 * @param maxBots most bots at one practice table (the table has one more seat, for the player)
 * @param startingBigBlinds everyone's starting stack (and a rebuy), in big blinds
 * @param idleCloseAfter a practice table closes after nothing from its player for this long
 * @param sweepInterval how often idle practice tables are looked for
 */
@ConfigurationProperties("app.practice")
public record PracticeProperties(Integer maxBots, Integer startingBigBlinds, Duration idleCloseAfter,
                                 Duration sweepInterval) {

    public PracticeProperties {
        maxBots = maxBots == null ? 8 : maxBots;
        startingBigBlinds = startingBigBlinds == null ? 100 : startingBigBlinds;
        idleCloseAfter = idleCloseAfter == null ? Duration.ofMinutes(10) : idleCloseAfter;
        sweepInterval = sweepInterval == null ? Duration.ofSeconds(30) : sweepInterval;
        if (maxBots < 1 || maxBots > 9 || startingBigBlinds < 1) {
            throw new IllegalArgumentException("app.practice: max-bots must be 1 to 9, starting-big-blinds positive");
        }
    }

    public static PracticeProperties defaults() {
        return new PracticeProperties(null, null, null, null);
    }
}
