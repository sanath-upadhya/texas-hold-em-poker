package com.poker.holdem.table.api;

import com.poker.holdem.table.practice.BotDifficulty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** A practice bot's difficulty and style, from 0 (cautious) to 100 (aggressive). */
public record PracticeBotRequest(@NotNull BotDifficulty difficulty, @NotNull @Min(0) @Max(100) Integer style) {}
