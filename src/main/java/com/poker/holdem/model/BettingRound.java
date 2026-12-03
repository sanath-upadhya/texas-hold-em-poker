package com.poker.holdem.model;

/** The stages of a hand, in order. */
public enum BettingRound {
    PRE_FLOP,
    FLOP,
    TURN,
    RIVER,
    SHOWDOWN;

    /** The following stage, or {@code SHOWDOWN} if already at showdown. */
    public BettingRound next() {
        return this == SHOWDOWN ? SHOWDOWN : values()[ordinal() + 1];
    }
}
