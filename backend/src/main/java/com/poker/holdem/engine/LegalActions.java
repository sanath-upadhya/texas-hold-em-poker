package com.poker.holdem.engine;

/**
 * What the player to act may do. {@code callAmount} is the chips a call adds (0 means check is
 * allowed). Raising (or betting, when nothing has been bet yet) to any total between
 * {@code minRaiseTo} and {@code maxRaiseTo} is allowed when {@code canRaise}; {@code maxRaiseTo}
 * is always the all-in total.
 */
public record LegalActions(
        int seat, boolean canCheck, long callAmount, boolean canRaise, long minRaiseTo, long maxRaiseTo) {}
