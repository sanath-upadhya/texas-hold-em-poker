package com.poker.holdem.table.bots;

/**
 * How a difficulty of bot decides its moves. {@link #RULES}: the numbers it shipped with;
 * {@link #TUNED}: the same logic with numbers tuned each night from practice hands;
 * {@link #MODEL}: a trained model (not built yet).
 */
public enum BotBrain {
    RULES,
    TUNED,
    MODEL
}
