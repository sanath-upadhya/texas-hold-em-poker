package com.poker.holdem.admin;

/** Whether a live account can sign in. */
public enum AccountStatus {
    ACTIVE,
    /** An admin locked it: no sign-in until an admin unlocks it. */
    LOCKED
}
