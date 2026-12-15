package com.poker.holdem.admin;

import jakarta.validation.constraints.Size;

/** Optionally, why an admin allows a held bonus, resets or unpauses an invite code (kept in the activity log). */
public record InviteDecisionRequest(@Size(max = 200) String reason) {
}
