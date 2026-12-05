package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Role;
import java.time.Instant;

/**
 * One change an admin made.
 *
 * @param admin who made it; null when it was made with scripts/set-role.sh
 * @param target the account changed ("Deleted player" once it's deleted)
 * @param fromRole for a role change, the role before
 * @param toRole for a role change, the role after
 * @param amount for a chip adjustment, chips added (positive) or removed (negative)
 * @param reason why, as the admin wrote it (required for chip adjustments)
 */
public record AdminActionResponse(long id, Instant createdAt, String admin, String target,
                                  AdminActionType action, Role fromRole, Role toRole, Long amount,
                                  String reason) {
}
