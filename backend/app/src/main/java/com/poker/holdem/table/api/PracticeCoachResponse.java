package com.poker.holdem.table.api;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The practice coach switch after a change. {@code table}: the caller's practice table after it
 * (null if they have none).
 */
public record PracticeCoachResponse(boolean on,
                                    @Schema(nullable = true, types = {"object", "null"}) TableStateResponse table) {}
