package com.poker.holdem.leaderboard;

import com.poker.holdem.persistence.entity.Avatar;

/**
 * One player's line on the leaderboard.
 *
 * @param name       the username, or "Deleted player" for a deleted account
 * @param avatar     null for a deleted account
 * @param you        whether this is the logged-in user
 * @param netChips   chips won minus chips lost in the period's hands
 * @param handsWon   hands where the player won at least part of a pot
 */
public record LeaderboardEntryResponse(int rank, String name, Avatar avatar, boolean deleted, boolean you,
                                       long netChips, long handsPlayed, long handsWon) {
}
