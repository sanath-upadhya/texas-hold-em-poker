package com.poker.holdem.user.topup;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * Whether the user can claim a free top-up now.
 *
 * @param available    true when their chips are under {@code threshold} and no cooldown runs
 * @param amount       chips a top-up would add now (0 when not available)
 * @param totalChips   balance plus chips at tables
 * @param threshold    they qualify when {@code totalChips} is under this
 * @param topUpTo      a top-up brings {@code totalChips} back up to this
 * @param nextTopUpAt  when the cooldown from the last top-up ends; null when none is running
 */
public record TopUpStatusResponse(boolean available, long amount, long totalChips, long threshold, long topUpTo,
                                  @Schema(nullable = true, types = {"string", "null"}, format = "date-time")
                                  Instant nextTopUpAt) {
}
