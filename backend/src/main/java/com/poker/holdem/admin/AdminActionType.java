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
    DEPLOY_CANCEL,
    /** Let a held invite bonus through (the target is the inviter); {@code detail} names the new player and the outcome. */
    INVITE_ALLOW,
    /** Refused a held invite bonus (the target is the inviter); {@code detail} names the new player. */
    INVITE_DENY,
    /** Gave a player a new invite code. */
    INVITE_CODE_RESET,
    /** Let a player's paused invite code work again. */
    INVITE_CODE_UNPAUSE
}
