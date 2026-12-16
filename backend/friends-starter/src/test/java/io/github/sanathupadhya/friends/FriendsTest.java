package io.github.sanathupadhya.friends;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.sanathupadhya.friends.Friends.Relation;
import io.github.sanathupadhya.migrations.ModuleMigrationsAutoConfiguration;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.NotAllowedException;
import io.github.sanathupadhya.webbasics.WebBasicsAutoConfiguration;
import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The starter against a real Postgres, with the app's accounts in memory ({@link TestUsers}). */
@Testcontainers(disabledWithoutDocker = true)
class FriendsTest {

    private final TestUsers users = new TestUsers();
    private final UUID alice = users.add("alice");
    private final UUID bob = users.add("bob");
    private final UUID carol = users.add("Carol");
    private final UUID bobby = users.add("bobby");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    DataSourceTransactionManagerAutoConfiguration.class, TransactionAutoConfiguration.class,
                    JdbcTemplateAutoConfiguration.class, JdbcClientAutoConfiguration.class,
                    FlywayAutoConfiguration.class, ModuleMigrationsAutoConfiguration.class,
                    WebBasicsAutoConfiguration.class, FriendsAutoConfiguration.class))
            .withBean(UserDirectory.class, () -> users)
            .withPropertyValues("spring.datasource.username=" + TestDatabases.POSTGRES.getUsername(),
                    "spring.datasource.password=" + TestDatabases.POSTGRES.getPassword(),
                    "friends.max-friends=2", "friends.max-waiting-requests=2");

    private void run(Consumer<Friends> test) {
        run(runner, (context, friends) -> test.accept(friends));
    }

    private void run(ApplicationContextRunner r, java.util.function.BiConsumer<AssertableApplicationContext, Friends> test) {
        r.withPropertyValues("spring.datasource.url=" + TestDatabases.newDatabaseUrl()).run(context -> {
            assertThat(context).hasNotFailed();
            test.accept(context, context.getBean(Friends.class));
        });
    }

    @Test
    void theModuleBringsItsOwnTable() {
        run(runner, (context, friends) -> {
            JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
            assertThat(jdbc.sql("SELECT version FROM flyway_friends_history WHERE type = 'SQL'")
                    .query(String.class).list()).containsExactly("1");
            assertThat(friends.overview(alice).friends()).isEmpty();
        });
    }

    @Test
    void requestThenAccept() {
        run(friends -> {
            assertThat(friends.request(alice, " BOB ")).isFalse();
            assertThat(friends.overview(alice).sent()).singleElement()
                    .satisfies(r -> assertThat(r.username()).isEqualTo("bob"))
                    .satisfies(r -> assertThat(r.avatar()).isEqualTo("AVATAR_BOB"));
            Friends.Request received = friends.overview(bob).received().getFirst();
            assertThat(received.username()).isEqualTo("alice");

            friends.accept(bob, received.id());

            assertThat(friends.overview(alice).friends()).extracting(Friends.Friend::username).containsExactly("bob");
            assertThat(friends.overview(bob).friends()).extracting(Friends.Friend::username).containsExactly("alice");
            assertThat(friends.overview(bob).received()).isEmpty();
            assertThatThrownBy(() -> friends.request(alice, "bob")).isInstanceOf(NotAllowedException.class)
                    .hasMessage("You're friends with bob already");
        });
    }

    @Test
    void askingSomeoneWhoAskedYouMakesYouFriendsAndAskingTwiceChangesNothing() {
        run(friends -> {
            friends.request(alice, "bob");
            assertThat(friends.request(alice, "bob")).isFalse();
            assertThat(friends.overview(alice).sent()).hasSize(1);
            assertThat(friends.request(bob, "alice")).isTrue();
            assertThat(friends.overview(alice).friends()).hasSize(1);
        });
    }

    @Test
    void friendsAreListedAToZWhateverTheCase() {
        run(friends -> {
            friends.befriendInvited(alice, carol);
            friends.befriendInvited(alice, bob);
            assertThat(friends.overview(alice).friends()).extracting(Friends.Friend::username)
                    .containsExactly("bob", "Carol");
        });
    }

    @Test
    void declineCancelAndRemoveDeleteTheRow() {
        run(friends -> {
            friends.request(alice, "bob");
            friends.decline(bob, friends.overview(bob).received().getFirst().id());
            assertThat(friends.overview(alice).sent()).isEmpty();

            friends.request(alice, "bob");
            long id = friends.overview(alice).sent().getFirst().id();
            assertThatThrownBy(() -> friends.cancel(bob, id)).isInstanceOf(NoSuchElementException.class);
            friends.cancel(alice, id);
            assertThat(friends.overview(bob).received()).isEmpty();

            friends.befriendInvited(alice, bob);
            friends.remove(bob, "ALICE");
            assertThat(friends.overview(alice).friends()).isEmpty();
            assertThatThrownBy(() -> friends.remove(bob, "alice")).isInstanceOf(NoSuchElementException.class)
                    .hasMessage("You aren't friends with alice");
        });
    }

    @Test
    void unknownPlayersAndYourselfAreRefused() {
        run(friends -> {
            assertThatThrownBy(() -> friends.request(alice, "nobody")).isInstanceOf(InvalidFieldException.class)
                    .hasMessage("No player called nobody");
            assertThatThrownBy(() -> friends.request(alice, "Alice")).isInstanceOf(InvalidFieldException.class)
                    .hasMessage("That's you");
        });
    }

    @Test
    void limits() {
        run(friends -> {
            friends.request(alice, "bob");
            friends.request(alice, "carol");
            assertThatThrownBy(() -> friends.request(alice, "bobby")).isInstanceOf(NotAllowedException.class)
                    .hasMessageContaining("2 friend requests waiting");

            friends.befriendInvited(bob, carol);
            friends.befriendInvited(bob, bobby);
            Friends.Request fromAlice = friends.overview(bob).received().getFirst();
            assertThatThrownBy(() -> friends.accept(bob, fromAlice.id())).isInstanceOf(NotAllowedException.class)
                    .hasMessage("You have the most friends allowed (2)");
            // An invited player whose inviter is full waits as a request instead.
            UUID dave = users.add("dave");
            assertThat(friends.befriendInvited(bob, dave)).isFalse();
            assertThat(friends.overview(bob).received()).extracting(Friends.Request::username).contains("dave");
        });
    }

    @Test
    void searchShowsHowEachPlayerStandsWithYou() {
        run(friends -> {
            friends.request(alice, "bob");
            friends.request(bobby, "alice");
            assertThat(friends.search(alice, "BO")).extracting(Friends.Found::username, Friends.Found::relation)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("bob", Relation.REQUEST_SENT),
                            org.assertj.core.groups.Tuple.tuple("bobby", Relation.REQUEST_RECEIVED));
            friends.request(alice, "bobby");
            assertThat(friends.search(alice, "bobby")).extracting(Friends.Found::relation).containsExactly(Relation.FRIEND);
            assertThat(friends.search(alice, "car")).extracting(Friends.Found::relation).containsExactly(Relation.NONE);
            assertThat(friends.search(alice, "al")).isEmpty();
            assertThatThrownBy(() -> friends.search(alice, " b ")).isInstanceOf(InvalidFieldException.class);
        });
    }

    @Test
    void deletedAccountsLeaveNothingBehind() {
        run(runner, (context, friends) -> {
            friends.befriendInvited(alice, bob);
            friends.request(carol, "alice");
            users.delete(carol);
            // Hidden at once, even before the app's deletion event arrives.
            assertThat(friends.overview(alice).received()).isEmpty();

            context.publishEvent(new AccountDeletedEvent(carol, Instant.now()));
            context.publishEvent(new AccountDeletedEvent(bob, Instant.now()));

            JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
            assertThat(jdbc.sql("SELECT count(*) FROM friendships").query(Integer.class).single()).isZero();
        });
    }

    @Test
    void withoutPresenceFriendsShowOffline() {
        run(friends -> {
            friends.befriendInvited(alice, bob);
            assertThat(friends.overview(alice).friends().getFirst().status()).isEqualTo(FriendStatus.OFFLINE);
        });
    }

    @Test
    void theAppsPresenceSaysWhoIsOnlineAndWhatTheyAreDoing() {
        FriendStatus playing = new FriendStatus(true, Instant.parse("2026-12-15T20:00:00Z"),
                new FriendActivity("PUBLIC", 12L, "Main Street 1"));
        run(runner.withBean(FriendPresence.class, () -> ids -> Map.of(bob, playing)), (context, friends) -> {
            friends.befriendInvited(alice, bob);
            friends.befriendInvited(alice, carol);
            assertThat(friends.overview(alice).friends()).extracting(Friends.Friend::status)
                    .containsExactly(playing, FriendStatus.OFFLINE);
        });
    }
}
