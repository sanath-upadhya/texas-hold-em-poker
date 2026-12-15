package com.poker.holdem.analytics;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The Analytics tab for the last {@code days} days ({@code from} to {@code to}, today included) in
 * {@code timeZone}.
 *
 * @param registered    accounts ever created, deleted ones included
 * @param deleted       accounts deleted so far (by the player or an admin); {@code registered}
 *                      minus this is how many still exist
 * @param signUps       accounts created in the range
 * @param deletions     accounts deleted in the range
 * @param deletionsByAdmin of those, how many an admin deleted (the rest the players themselves)
 * @param activePlayers accounts dealt into at least one public or private hand in the range
 * @param handsPlayed   hands finished at public and private tables in the range (practice hands
 *                      are never saved)
 * @param invites       sign-ups from invites and invite bonuses
 * @param playingNow    accounts seated at an open table right now (not cached)
 * @param tablesInPlay  open tables with at least one of them
 * @param updatedAt     when the other numbers were worked out (at most 5 minutes ago)
 * @param daily         one entry per day, oldest first, zeros included
 */
public record AnalyticsSummaryResponse(int days, String timeZone, LocalDate from, LocalDate to,
                                       long registered, long deleted, long signUps, long deletions,
                                       long deletionsByAdmin, long activePlayers, long handsPlayed,
                                       AnalyticsInvitesResponse invites,
                                       long playingNow, long tablesInPlay, Instant updatedAt,
                                       List<AnalyticsDayResponse> daily) {
}
