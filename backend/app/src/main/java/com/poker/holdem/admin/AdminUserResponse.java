package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.Role;
import java.time.Instant;
import java.util.List;

/**
 * A player's page in the admin console.
 *
 * @param status locked by an admin or not
 * @param lockedAt when it was locked; null if it isn't
 * @param self the admin's own account (the console offers no actions on it)
 * @param balance chips not at a table
 * @param atTables chips in front of them at tables
 * @param netWon chips won minus lost in public-table hands (what the leaderboard counts)
 * @param chipHistory latest balance changes, newest first
 * @param actions latest admin changes to this account, newest first
 */
public record AdminUserResponse(String username, String email, Avatar avatar, Role role, AccountStatus status,
                                Instant lockedAt, boolean self,
                                Instant createdAt, Instant lastSeenAt, long balance, long atTables,
                                List<AdminSeatResponse> seats, long handsPlayed, long netWon,
                                List<AdminChipChangeResponse> chipHistory, List<AdminActionResponse> actions) {
}
