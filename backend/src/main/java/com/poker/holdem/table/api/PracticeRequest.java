package com.poker.holdem.table.api;

import com.poker.holdem.table.practice.BotDifficulty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * A new practice table: the blinds of a public stake level ({@code levelId}), a clock speed id
 * from {@code GET /api/practice/options} (omitted: the first), and one entry per bot.
 */
public record PracticeRequest(@NotBlank String levelId, String speed, @NotEmpty List<@Valid @NotNull Bot> bots) {

    /** A bot's difficulty and style, from 0 (cautious) to 100 (aggressive). */
    public record Bot(@NotNull BotDifficulty difficulty, @NotNull @Min(0) @Max(100) Integer style) {}
}
