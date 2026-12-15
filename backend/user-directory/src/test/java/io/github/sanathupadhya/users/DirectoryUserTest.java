package io.github.sanathupadhya.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class DirectoryUserTest {

    private static final DirectoryUser ALICE = new DirectoryUser(UUID.randomUUID(), "alice", "FOX", false, false);
    private static final DirectoryUser GONE = new DirectoryUser(UUID.randomUUID(), "deleted-1", null, true, false);

    @Test
    void deletedAccountsShowAsDeletedPlayer() {
        assertThat(ALICE.displayName()).isEqualTo("alice");
        assertThat(GONE.displayName()).isEqualTo(DirectoryUser.DELETED_NAME);
    }

    @Test
    void findByIdSkipsDeletedAccounts() {
        UserDirectory directory = new UserDirectory() {
            final Map<UUID, DirectoryUser> all = List.of(ALICE, GONE).stream()
                    .collect(Collectors.toMap(DirectoryUser::id, Function.identity()));

            @Override
            public Optional<DirectoryUser> findByUsername(String username) {
                return Optional.empty();
            }

            @Override
            public Map<UUID, DirectoryUser> findAllById(Collection<UUID> ids) {
                return ids.stream().filter(all::containsKey).collect(Collectors.toMap(id -> id, all::get));
            }

            @Override
            public List<DirectoryUser> search(String prefix, int limit, Set<UUID> excluding) {
                return List.of();
            }
        };
        assertThat(directory.findById(ALICE.id())).contains(ALICE);
        assertThat(directory.findById(GONE.id())).isEmpty();
        assertThat(directory.findById(UUID.randomUUID())).isEmpty();
    }
}
