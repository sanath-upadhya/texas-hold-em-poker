package io.github.sanathupadhya.users;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * How a feature module looks up accounts without knowing where they are kept. The host app
 * provides one implementation (a Spring bean); modules store only user ids and ask here for names
 * and avatars. When an account is deleted the host publishes an {@link AccountDeletedEvent}.
 */
public interface UserDirectory {

    /** The live (not deleted) account with this username, in any case; surrounding spaces are ignored. */
    Optional<DirectoryUser> findByUsername(String username);

    /** The live account with this id. */
    default Optional<DirectoryUser> findById(UUID id) {
        return Optional.ofNullable(findAllById(Set.of(id)).get(id)).filter(u -> !u.deleted());
    }

    /**
     * The accounts with these ids, deleted ones included (marked {@link DirectoryUser#deleted()}), so
     * old rows can still show {@link DirectoryUser#DELETED_NAME}. Ids with no account are left out.
     */
    Map<UUID, DirectoryUser> findAllById(Collection<UUID> ids);

    /**
     * Live accounts whose username starts with {@code prefix} (any case), not in {@code excluding}:
     * an exact match first, then shorter names, then alphabetically; at most {@code limit}.
     */
    List<DirectoryUser> search(String prefix, int limit, Set<UUID> excluding);
}
