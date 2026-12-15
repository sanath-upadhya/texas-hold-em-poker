package com.poker.holdem.table.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A new private table: its name, the blinds of a public stake level ({@code levelId}), the number
 * of seats and a clock speed id from {@code GET /api/private-tables/options} (omitted: the first).
 */
public record CreatePrivateTableRequest(@NotBlank @Size(max = 40) String name, @NotBlank String levelId,
                                        int seats, String speed) {}
