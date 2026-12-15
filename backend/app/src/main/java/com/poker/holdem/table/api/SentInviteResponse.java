package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.table.PrivateTableInvites.Status;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * An invite the host sent: WAITING for an answer, JOINED (the player is a member, also if they
 * came in with the link), DECLINED, or EXPIRED (unanswered for too long). Inviting a DECLINED or
 * EXPIRED player again sends it afresh.
 */
public record SentInviteResponse(
        long id, String username, @Schema(nullable = true, types = {"string", "null"}) Avatar avatar,
        Status status, Instant sentAt) {}
