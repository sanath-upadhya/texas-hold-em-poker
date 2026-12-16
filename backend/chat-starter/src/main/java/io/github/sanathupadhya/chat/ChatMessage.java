package io.github.sanathupadhya.chat;

import java.time.Instant;
import java.util.UUID;

/**
 * One chat message as everyone sees it (swear words already masked).
 *
 * @param room the room it was written in (your key, such as a table's id)
 * @param username the writer's name; "Deleted player" (and no avatar) for a deleted account
 * @param avatar the host's avatar key, or {@code null}
 */
public record ChatMessage(long id, String room, UUID userId, String username, String avatar, String text,
                          Instant sentAt) {
}
