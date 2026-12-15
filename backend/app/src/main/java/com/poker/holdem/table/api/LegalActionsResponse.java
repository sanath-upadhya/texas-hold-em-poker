package com.poker.holdem.table.api;

/**
 * What the viewer may do. When {@code yourTurn} is false the other fields are zero/false.
 * {@code callAmount} 0 means check; raises (or bets) go to a total between {@code minRaiseTo} and
 * {@code maxRaiseTo} (all-in).
 */
public record LegalActionsResponse(
        boolean yourTurn, boolean canCheck, long callAmount, boolean canRaise, long minRaiseTo, long maxRaiseTo) {}
