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
 */
@ConfigurationProperties("app.tables")
public record TableRuntimeProperties(
        Duration actionTimeout, Duration timeBank, Duration nextHandDelay, Duration botThinkTime) {

    public TableRuntimeProperties {
        actionTimeout = actionTimeout == null ? Duration.ofSeconds(30) : actionTimeout;
        timeBank = timeBank == null ? Duration.ofSeconds(45) : timeBank;
        nextHandDelay = nextHandDelay == null ? Duration.ofSeconds(4) : nextHandDelay;
        botThinkTime = botThinkTime == null ? Duration.ofMillis(1200) : botThinkTime;
    }

    /** These settings with a table's own clock; a null value keeps the server default. */
    public TableRuntimeProperties withClock(Long actionTimeoutMs, Long timeBankMs) {
        return new TableRuntimeProperties(
                actionTimeoutMs == null ? actionTimeout : Duration.ofMillis(actionTimeoutMs),
                timeBankMs == null ? timeBank : Duration.ofMillis(timeBankMs), nextHandDelay, botThinkTime);
    }

    public static TableRuntimeProperties defaults() {
        return new TableRuntimeProperties(null, null, null, null);
    }
}
