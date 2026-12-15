package com.poker.holdem.persistence.entity;

/** Why a user's chip balance changed. */
public enum ChipTransactionType {
    DEPOSIT,
    BUY_IN,
    CASH_OUT,
    BONUS,
    ADJUSTMENT,
    /** A free top-up for a player who ran low on chips. */
    TOP_UP,
    /** For inviting a player who went on to play (note = who). */
    INVITE_BONUS
}
