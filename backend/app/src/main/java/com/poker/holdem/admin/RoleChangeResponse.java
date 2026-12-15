package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Role;

/** An account's role after a change, and what it was before. */
public record RoleChangeResponse(String username, Role role, Role previousRole) {
}
