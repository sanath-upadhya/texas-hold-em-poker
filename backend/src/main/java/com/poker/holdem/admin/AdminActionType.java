package com.poker.holdem.admin;

/** What an admin changed (a row in {@code admin_actions}). */
public enum AdminActionType {
    ROLE_CHANGE,
    CHIP_ADJUSTMENT,
    LOCK,
    UNLOCK,
    DELETE
}
