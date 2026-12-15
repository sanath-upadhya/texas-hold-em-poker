package com.poker.holdem.analytics;

import java.time.LocalDate;

/**
 * One day on the Analytics tab, in the viewer's time zone; {@code deletions} = accounts deleted that
 * day, {@code inviteSignUps} = of that day's sign-ups, those through an invite.
 */
public record AnalyticsDayResponse(LocalDate date, long signUps, long activePlayers, long handsPlayed,
                                   long deletions, long inviteSignUps) {
}
