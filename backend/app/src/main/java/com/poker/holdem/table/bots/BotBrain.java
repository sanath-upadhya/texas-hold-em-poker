package com.poker.holdem.table.bots;

/**
 * How a difficulty of bot decides its moves. {@link #RULES}: the numbers it shipped with;
 * {@link #TUNED}: the same logic with numbers tuned each night from practice hands;
 * {@link #MODEL}: the trained model ({@code table/bots/model}), with Tuned whenever no model is loaded.
 */
public enum BotBrain {
    RULES,
    TUNED,
    MODEL
}
