package com.poker.holdem.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The game's {@link UserDirectory} on the real users table. */
class UserDirectoryTest extends ApiTestBase {

    @Autowired UserDirectory directory;
    @Autowired UserRepository users;
    @Autowired UserService userService;
    @Autowired JdbcClient jdbc;

    private UUID dana;
    private UUID danae;
    private UUID dan;
    private UUID gone;

    @BeforeEach
    void setUp() {
        dana = user("Dana", Avatar.values()[0]);
        danae = user("danae", Avatar.values()[0]);
        dan = user("dan", Avatar.values()[0]);
        gone = user("dangone", Avatar.values()[0]);
        userService.erase(users.findById(gone).orElseThrow());
        jdbc.sql("UPDATE users SET locked_at = now() WHERE id = :id").param("id", danae).update();
    }

    @Test
    void findsLiveAccountsByUsernameInAnyCase() {
        assertThat(directory.findByUsername("  dANA ")).get().satisfies(u -> {
            assertThat(u.id()).isEqualTo(dana);
            assertThat(u.username()).isEqualTo("Dana");
            assertThat(u.avatar()).isEqualTo(Avatar.values()[0].name());
            assertThat(u.deleted()).isFalse();
        });
        assertThat(directory.findByUsername("nobody")).isEmpty();
        assertThat(directory.findByUsername(null)).isEmpty();
    }

    @Test
    void findAllByIdKeepsDeletedAccountsMarked() {
        var found = directory.findAllById(List.of(dana, gone, danae, UUID.randomUUID()));
        assertThat(found).containsOnlyKeys(dana, gone, danae);
        assertThat(found.get(gone).deleted()).isTrue();
        assertThat(found.get(gone).displayName()).isEqualTo(DirectoryUser.DELETED_NAME);
        assertThat(found.get(danae).locked()).isTrue();
        assertThat(directory.findAllById(List.of())).isEmpty();
        assertThat(directory.findById(gone)).isEmpty();
        assertThat(directory.findById(dana)).isPresent();
    }

    @Test
    void searchPutsExactMatchFirstThenShorterNames() {
        assertThat(directory.search("DAN", 10, Set.of()).stream().map(DirectoryUser::username))
                .containsExactly("dan", "Dana", "danae");
        assertThat(directory.search("dan", 10, Set.of(dan)).stream().map(DirectoryUser::username))
                .containsExactly("Dana", "danae");
        assertThat(directory.search("dan", 1, Set.of())).hasSize(1);
        assertThat(directory.search("d_n", 10, Set.of())).isEmpty();
    }

    private UUID user(String name, Avatar avatar) {
        return users.saveAndFlush(new UserEntity(name, name + "@example.com", "x", avatar)).getId();
    }
}
