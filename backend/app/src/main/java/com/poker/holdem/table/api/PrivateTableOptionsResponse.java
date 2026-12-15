package com.poker.holdem.table.api;

import java.util.List;

/**
 * The choices for a new private table: blinds, clock speeds (Normal, Turbo, then Relaxed with an
 * {@code actionSeconds} of 0, meaning no clock) and the seat range.
 */
public record PrivateTableOptionsResponse(int minSeats, int maxSeats, List<PrivateTableBlindsResponse> blinds,
                                          List<TableSpeedResponse> speeds) {}
