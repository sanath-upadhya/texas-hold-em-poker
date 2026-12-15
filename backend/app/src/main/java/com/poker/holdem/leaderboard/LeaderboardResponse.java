package com.poker.holdem.leaderboard;

import java.time.Instant;
import java.util.List;

/**
 * The leaderboard for a period.
 *
 * @param startsAt when the period started (null for all time)
 * @param endsAt   when the board starts over (null for all time)
 * @param entries  the top players, best first
 * @param you      the logged-in user's line, or null if they played no hands in the period
 */
public record LeaderboardResponse(LeaderboardPeriod period, Instant startsAt, Instant endsAt,
                                  List<LeaderboardEntryResponse> entries, LeaderboardEntryResponse you) {
}
