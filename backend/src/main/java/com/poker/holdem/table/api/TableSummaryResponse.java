package com.poker.holdem.table.api;

/** A table in the lobby. Chips are play chips. */
public record TableSummaryResponse(
        long id, String name, long smallBlind, long bigBlind, long ante, long minBuyIn, long maxBuyIn,
        int maxSeats, int players) {}
