package com.poker.holdem.table;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Timing of live tables, under {@code app.tables}.
 *
 * @param actionTimeout time a player gets for each decision
 * @param timeBank extra time each player can spend across decisions once the action timeout runs
 *     out; when it is used up the player is checked or folded
 * @param nextHandDelay pause between the end of one hand and the start of the next
 * @param botThinkTime how long a bot waits before acting, so people can follow the hand
 * @param sitOutAfterMissedTurns a person whose clock runs out this many turns in a row is sat out
 *     (as if they pressed Sit out; they come back with I'm back), so a closed tab stops being dealt
 *     in; 0 = never
 * @param standUpWhenAway a seated person with no page of the app open this long (by
 *     {@code users.last_seen_at}) is sat out, folded for on their turn, and stood up once their
 *     hand ends, their stack back to their balance; zero = never
 */
@ConfigurationProperties("app.tables")
public record TableRuntimeProperties(
        Duration actionTimeout, Duration timeBank, Duration nextHandDelay, Duration botThinkTime,
        Integer sitOutAfterMissedTurns, Duration standUpWhenAway) {

    public TableRuntimeProperties {
        actionTimeout = actionTimeout == null ? Duration.ofSeconds(30) : actionTimeout;
        timeBank = timeBank == null ? Duration.ofSeconds(45) : timeBank;
        nextHandDelay = nextHandDelay == null ? Duration.ofSeconds(4) : nextHandDelay;
        botThinkTime = botThinkTime == null ? Duration.ofMillis(1200) : botThinkTime;
        sitOutAfterMissedTurns = sitOutAfterMissedTurns == null ? 2 : sitOutAfterMissedTurns;
        standUpWhenAway = standUpWhenAway == null ? Duration.ofMinutes(5) : standUpWhenAway;
    }

    /** These settings with a table's own clock; a null value keeps the server default. */
    public TableRuntimeProperties withClock(Long actionTimeoutMs, Long timeBankMs) {
        return new TableRuntimeProperties(
                actionTimeoutMs == null ? actionTimeout : Duration.ofMillis(actionTimeoutMs),
                timeBankMs == null ? timeBank : Duration.ofMillis(timeBankMs), nextHandDelay, botThinkTime,
                sitOutAfterMissedTurns, standUpWhenAway);
    }

    public static TableRuntimeProperties defaults() {
        return new TableRuntimeProperties(null, null, null, null, null, null);
    }
}
