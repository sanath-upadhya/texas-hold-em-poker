package com.poker.holdem.table.api;

/** What one opponent likely holds, read from their betting: about the best {@code topPercent}% of hands. */
public record CoachReadResponse(int seat, String name, int topPercent) {}
