package com.poker.holdem.chat;

import com.poker.holdem.persistence.entity.Avatar;
import java.time.Instant;

/** One line of table chat. {@code username} is "Deleted player" (no avatar) for a deleted account. */
public record ChatMessage(long id, long tableId, String username, Avatar avatar, String text, Instant sentAt) {
}
