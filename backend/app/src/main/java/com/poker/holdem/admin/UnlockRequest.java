package com.poker.holdem.admin;

import jakarta.validation.constraints.Size;

/** Optionally, why an admin unlocks an account (kept in the activity log). */
public record UnlockRequest(@Size(max = 200) String reason) {
}
