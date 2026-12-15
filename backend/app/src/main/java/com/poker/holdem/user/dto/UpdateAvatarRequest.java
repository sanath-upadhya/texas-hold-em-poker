package com.poker.holdem.user.dto;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * The avatar to switch to. A plain string (not the enum) so an unknown value gets a field error
 * instead of an unreadable-body error; the API docs still list the allowed values.
 */
public record UpdateAvatarRequest(
        @NotBlank @Schema(implementation = Avatar.class, requiredMode = Schema.RequiredMode.REQUIRED)
        String avatar) {
}
