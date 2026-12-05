package com.poker.holdem.friends.api;

import com.poker.holdem.friends.Presence;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Where a friend is playing: at a public table ({@code tableId} and {@code tableName} set, so you
 * can join them), at a private table (never named), or at their practice table.
 */
public record PlayingResponse(
        Presence.Kind kind,
        @Schema(nullable = true, types = {"integer", "null"}, format = "int64") Long tableId,
        @Schema(nullable = true, types = {"string", "null"}) String tableName) {

    static PlayingResponse of(Presence.Playing playing) {
        return playing == null ? null : new PlayingResponse(playing.kind(), playing.tableId(), playing.tableName());
    }
}
