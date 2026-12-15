package com.poker.holdem.table.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * A new practice table: the blinds of a public stake level ({@code levelId}), a clock speed id
 * from {@code GET /api/practice/options} (omitted: the first), and one entry per bot.
 */
public record PracticeRequest(@NotBlank String levelId, String speed,
                              @NotEmpty List<@Valid @NotNull PracticeBotRequest> bots) {}
