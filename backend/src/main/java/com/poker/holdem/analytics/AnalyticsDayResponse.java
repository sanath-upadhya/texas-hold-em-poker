package com.poker.holdem.analytics;

import java.time.LocalDate;

/** One day on the Analytics tab, in the viewer's time zone. */
public record AnalyticsDayResponse(LocalDate date, long signUps, long activePlayers, long handsPlayed) {
}
