package com.poker.holdem.model;

public enum PlayerStatus {
    /** In the current hand and able to act. */
    ACTIVE,
    /** Has folded the current hand. */
    FOLDED,
    /** Has committed all chips; still in the hand but cannot act further. */
    ALL_IN,
    /** Seated but not being dealt in. */
    SITTING_OUT,
    /** Has no chips left. */
    BUSTED
}
