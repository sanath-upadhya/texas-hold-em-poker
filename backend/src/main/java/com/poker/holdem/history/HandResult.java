package com.poker.holdem.history;

/** How a hand ended for one player, as the history list shows it. */
public enum HandResult {
    /** Everyone else folded. */
    WON,
    WON_SHOWDOWN,
    /** Won part of a pot at showdown, shared with another player. */
    SPLIT,
    LOST_SHOWDOWN,
    FOLDED
}
