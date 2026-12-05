package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The role to give, and optionally why (kept in the activity log). The role is a plain string
 * (not the enum) so an unknown value gets a field error instead of an unreadable-body error; the
 * API docs still list the allowed values.
 */
public record ChangeRoleRequest(
        @NotBlank @Schema(implementation = Role.class, requiredMode = Schema.RequiredMode.REQUIRED)
        String role,
        @Size(max = 200) String reason) {
}
