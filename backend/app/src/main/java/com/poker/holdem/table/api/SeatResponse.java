package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.Avatar;
import java.util.List;

/**
 * A taken seat. {@code status} is ACTIVE, FOLDED or ALL_IN for players in the running hand, and
 * NOT_IN_HAND otherwise. {@code holeCards} holds card codes, only for the viewer's own seat.
 */
public record SeatResponse(
        int seat, String playerId, String name, Avatar avatar, long stack, boolean sittingOut,
        String status, long streetBet, List<String> holeCards) {}
