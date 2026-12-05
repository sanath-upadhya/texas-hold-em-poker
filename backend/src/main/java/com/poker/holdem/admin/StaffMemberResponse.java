package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Role;

/** A live account with a role above Player. */
public record StaffMemberResponse(String username, Role role) {
}
