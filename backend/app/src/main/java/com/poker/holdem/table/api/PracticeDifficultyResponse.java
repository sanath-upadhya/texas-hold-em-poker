package com.poker.holdem.table.api;

import com.poker.holdem.table.practice.BotDifficulty;

/** A bot difficulty; {@code available} is false for ones that can't be picked yet. */
public record PracticeDifficultyResponse(BotDifficulty id, String name, boolean available) {}
