package io.github.sanathupadhya.users;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The host deleted an account. Published inside the deleting transaction (a Spring application
 * event), so a module that removes the account's rows on it either commits with the deletion or
 * rolls back with it.
 */
public record AccountDeletedEvent(UUID userId, Instant deletedAt) {

    public AccountDeletedEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(deletedAt, "deletedAt");
    }
}
