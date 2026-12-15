package io.github.sanathupadhya.users;

import java.util.Objects;
import java.util.UUID;

/**
 * One account as feature modules see it.
 *
 * @param id the account's id, what modules store (a plain UUID, no foreign key)
 * @param username the name to show; for a deleted account whatever the host keeps (show {@link #displayName()})
 * @param avatar the host's avatar key, or {@code null} for none
 * @param deleted the account was deleted (its id may still be in a module's old rows)
 * @param locked an admin locked the account
 */
public record DirectoryUser(UUID id, String username, String avatar, boolean deleted, boolean locked) {

    /** What to call a deleted account. */
    public static final String DELETED_NAME = "Deleted player";

    public DirectoryUser {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(username, "username");
    }

    /** The username, or {@value #DELETED_NAME} for a deleted account. */
    public String displayName() {
        return deleted ? DELETED_NAME : username;
    }
}
