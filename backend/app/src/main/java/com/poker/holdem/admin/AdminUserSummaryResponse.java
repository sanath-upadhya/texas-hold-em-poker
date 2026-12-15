package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.Role;
import java.time.Instant;

/**
 * A player in the admin search results.
 *
 * @param email masked ({@code a***@example.com}); the player page shows it in full
 * @param chips balance plus chips at tables
 * @param lastSeenAt when they last used the app (ignores "Appear offline"); null if never
 * @param playing has a seat at an open table
 * @param status locked by an admin or not
 */
public record AdminUserSummaryResponse(String username, String email, Avatar avatar, Role role, long chips,
                                       long handsPlayed, Instant lastSeenAt, boolean playing,
                                       AccountStatus status) {
}
