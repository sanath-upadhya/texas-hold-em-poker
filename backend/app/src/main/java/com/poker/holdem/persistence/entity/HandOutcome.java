package com.poker.holdem.persistence.entity;

/** How a player's involvement in a hand ended. */
public enum HandOutcome {
    FOLDED,
    /** Reached showdown and showed. */
    SHOWDOWN,
    /** Reached showdown and threw the cards away unseen: they could not win any pot. */
    MUCKED,
    WON_UNCONTESTED
}
