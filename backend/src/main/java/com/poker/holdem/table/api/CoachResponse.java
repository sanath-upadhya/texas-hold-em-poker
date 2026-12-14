package com.poker.holdem.table.api;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The practice coach at the viewer's practice table. {@code on} is the viewer's Coach switch.
 * {@code hint} is advice for the viewer's turn (null when it isn't their turn or the coach is
 * off); {@code note} says how their last move compared (kept until their next move; null before
 * their first, or with the coach off).
 */
public record CoachResponse(
        boolean on,
        @Schema(nullable = true, types = {"object", "null"}) CoachHintResponse hint,
        @Schema(nullable = true, types = {"object", "null"}) CoachNoteResponse note) {}
