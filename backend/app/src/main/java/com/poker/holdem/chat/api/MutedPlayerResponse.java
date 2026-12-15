package com.poker.holdem.chat.api;

import com.poker.holdem.persistence.entity.Avatar;
import java.time.Instant;

/** A player you muted in table chat, and since when. */
public record MutedPlayerResponse(String username, Avatar avatar, Instant mutedAt) {
}
