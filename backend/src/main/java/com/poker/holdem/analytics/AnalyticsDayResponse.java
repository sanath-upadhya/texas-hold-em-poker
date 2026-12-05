package com.poker.holdem.analytics;

import java.time.LocalDate;

/** One day on the Analytics tab, in the viewer's time zone; {@code deletions} = accounts deleted that day. */
public record AnalyticsDayResponse(LocalDate date, long signUps, long activePlayers, long handsPlayed,
                                   long deletions) {
}
