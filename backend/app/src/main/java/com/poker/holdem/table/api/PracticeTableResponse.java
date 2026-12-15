package com.poker.holdem.table.api;

/** The player's practice table; play it through {@code /api/tables/{tableId}} and the WebSocket. */
public record PracticeTableResponse(long tableId) {}
