package com.poker.holdem.table.api;

import java.util.List;

/** A public stake level in the lobby: its settings and its open tables. Chips are play chips. */
public record StakeLevelResponse(
        String id, String name, long smallBlind, long bigBlind, long ante, long minBuyIn, long maxBuyIn,
        int seats, List<TableSummaryResponse> tables) {}
