package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What an invite link shows before joining: the table, who hosts it and how full it is.
 * {@code member} is true if the caller has joined already. An {@code actionSeconds} of 0 means no
 * clock.
 *
 * @param hostName   the host's username, or "Deleted player"
 * @param hostAvatar null for a deleted account
 */
public record PrivateTableInviteResponse(
        long tableId, String name, String hostName,
        @Schema(nullable = true, types = {"string", "null"}) Avatar hostAvatar,
        long smallBlind, long bigBlind, long ante, long minBuyIn, long maxBuyIn, int maxSeats, int players,
        String speed, String speedName, long actionSeconds, long timeBankSeconds, boolean member, boolean closing) {}
