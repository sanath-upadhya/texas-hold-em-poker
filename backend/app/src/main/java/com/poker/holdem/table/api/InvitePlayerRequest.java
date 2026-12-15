package com.poker.holdem.table.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The host invites the player with this username (any letter case) to their private table. */
public record InvitePlayerRequest(@NotBlank @Size(max = 32) String username) {}
