package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A private table as its members see it. Anyone can join with {@code inviteCode} (the link is
 * {@code /join/{inviteCode}}); {@code host} is true for the player who opened it, who alone can
 * renew the code or close the table. {@code closing}: the host closed it and it ends after the
 * running hand. An {@code actionSeconds} of 0 means no clock.
 *
 * @param hostName   the host's username, or "Deleted player"
 * @param hostAvatar null for a deleted account
 */
public record PrivateTableResponse(
        long id, String name, boolean host, String hostName,
        @Schema(nullable = true, types = {"string", "null"}) Avatar hostAvatar,
        String inviteCode, long smallBlind, long bigBlind, long ante, long minBuyIn, long maxBuyIn, int maxSeats,
        int players, String speed, String speedName, long actionSeconds, long timeBankSeconds, boolean closing) {}
