package com.poker.holdem.table.api;

/** Blinds a private table can have (a public stake level's), with its buy-in range and usual seat count. */
public record PrivateTableBlindsResponse(String levelId, long smallBlind, long bigBlind, long ante, long minBuyIn,
                                         long maxBuyIn, int seats) {}
