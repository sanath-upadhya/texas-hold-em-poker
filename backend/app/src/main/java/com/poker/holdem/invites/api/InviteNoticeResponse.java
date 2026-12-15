package com.poker.holdem.invites.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A lobby notice for the inviter: {@code JOINED} (someone signed up through your invite) or
 * {@code PAID} (their {@code chips} bonus went to your balance).
 */
public record InviteNoticeResponse(
        @Schema(allowableValues = {"JOINED", "PAID"}) String kind,
        String username,
        @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        Instant at,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long chips) {}
