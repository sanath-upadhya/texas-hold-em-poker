package com.poker.holdem.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Deletes an account for good.
 *
 * @param reason why (kept in the activity log)
 * @param confirmUsername the account's username, typed again so a slip can't delete the wrong one
 */
public record AdminDeleteRequest(
        @NotBlank @Size(max = 200) @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason,
        @NotBlank @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String confirmUsername) {
}
