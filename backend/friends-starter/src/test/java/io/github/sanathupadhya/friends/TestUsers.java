package io.github.sanathupadhya.friends;

import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The app's accounts as the module sees them, kept in memory. */
final class TestUsers implements UserDirectory {

    private final Map<UUID, DirectoryUser> accounts = new LinkedHashMap<>();

    UUID add(String username) {
        UUID id = UUID.randomUUID();
        accounts.put(id, new DirectoryUser(id, username, "AVATAR_" + username.toUpperCase(Locale.ROOT), false, false));
        return id;
    }

    void delete(UUID id) {
        accounts.put(id, new DirectoryUser(id, "deleted-" + id, null, true, false));
    }

    @Override
    public Optional<DirectoryUser> findByUsername(String username) {
        String name = username.strip();
        return accounts.values().stream().filter(u -> !u.deleted() && u.username().equalsIgnoreCase(name)).findFirst();
    }

    @Override
    public Map<UUID, DirectoryUser> findAllById(Collection<UUID> ids) {
        Map<UUID, DirectoryUser> result = new LinkedHashMap<>();
        ids.forEach(id -> Optional.ofNullable(accounts.get(id)).ifPresent(u -> result.put(id, u)));
        return result;
    }

    @Override
    public List<DirectoryUser> search(String prefix, int limit, Set<UUID> excluding) {
        String q = prefix.strip().toLowerCase(Locale.ROOT);
        return accounts.values().stream()
                .filter(u -> !u.deleted() && !excluding.contains(u.id()) && u.username().toLowerCase(Locale.ROOT).startsWith(q))
                .sorted(Comparator.comparing((DirectoryUser u) -> !u.username().equalsIgnoreCase(q))
                        .thenComparing(u -> u.username().length()).thenComparing(DirectoryUser::username))
                .limit(limit).toList();
    }
}
