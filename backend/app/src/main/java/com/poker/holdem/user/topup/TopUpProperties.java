package com.poker.holdem.user.topup;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.top-up}: free chips for players who run low.
 *
 * @param threshold a player qualifies when all their chips (balance plus chips at tables) add up
 *                  to less than this
 * @param topUpTo   a top-up brings their chips back up to this many
 * @param cooldown  time between top-ups, counted from the last one claimed
 */
@ConfigurationProperties("app.top-up")
public record TopUpProperties(Long threshold, Long topUpTo, Duration cooldown) {

    public TopUpProperties {
        threshold = threshold == null ? 1_000 : threshold;
        topUpTo = topUpTo == null ? 10_000 : topUpTo;
        cooldown = cooldown == null ? Duration.ofHours(24) : cooldown;
        if (threshold <= 0 || topUpTo < threshold) {
            throw new IllegalStateException("app.top-up needs 0 < threshold <= top-up-to");
        }
        if (cooldown.isNegative()) {
            throw new IllegalStateException("app.top-up.cooldown must not be negative");
        }
    }
}
