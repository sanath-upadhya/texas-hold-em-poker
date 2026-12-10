package com.poker.holdem.admin;

/** What an admin changed (a row in {@code admin_actions}). */
public enum AdminActionType {
    ROLE_CHANGE,
    CHIP_ADJUSTMENT,
    LOCK,
    UNLOCK,
    DELETE,
    /** Switched a difficulty of bot to another brain; {@code detail} says which. */
    BOT_BRAIN,
    /** Rolled a difficulty's tuning back to an older version's numbers. */
    BOT_ROLLBACK,
    BOT_TUNING_PAUSE,
    BOT_TUNING_RESUME,
    /** Started a tuning run at once ("Run tuning now"). */
    BOT_TUNING_RUN,
    /** Asked for a deploy of the newest release (Deploy latest); {@code detail} is its version. */
    DEPLOY,
    /** Cancelled a deploy before the server started it; {@code detail} is its version. */
    DEPLOY_CANCEL
}
