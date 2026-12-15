package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * An invite to a private table waiting for your answer: who sent it, when, and the table. An
 * {@code actionSeconds} of 0 means no clock.
 *
 * @param invitedBy       the host's username, or "Deleted player"
 * @param invitedByAvatar null for a deleted account
 */
public record ReceivedInviteResponse(
        long id, String invitedBy,
        @Schema(nullable = true, types = {"string", "null"}) Avatar invitedByAvatar,
        Instant sentAt, long tableId, String name, long smallBlind, long bigBlind, long ante, long minBuyIn,
        long maxBuyIn, int maxSeats, int players, String speed, String speedName, long actionSeconds,
        long timeBankSeconds) {}
