package com.poker.holdem.table.api;

/**
 * A table in the lobby. Chips are play chips. {@code speed} is the id of its clock speed, with
 * {@code actionSeconds} per decision and a {@code timeBankSeconds} time bank.
 */
public record TableSummaryResponse(
        long id, String name, long smallBlind, long bigBlind, long ante, long minBuyIn, long maxBuyIn,
        int maxSeats, int players, String speed, long actionSeconds, long timeBankSeconds) {}
