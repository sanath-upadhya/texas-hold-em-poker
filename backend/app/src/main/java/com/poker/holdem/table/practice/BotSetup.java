package com.poker.holdem.table.practice;

/** One practice bot: how well it plays and its style, 0 (cautious) to 100 (aggressive). */
public record BotSetup(BotDifficulty difficulty, int style) {}
