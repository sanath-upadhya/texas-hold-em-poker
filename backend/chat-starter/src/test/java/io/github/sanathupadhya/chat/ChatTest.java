package io.github.sanathupadhya.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.sanathupadhya.migrations.ModuleMigrationsAutoConfiguration;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.NotAllowedException;
import io.github.sanathupadhya.webbasics.WebBasicsAutoConfiguration;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.function.BiConsumer;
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
class ChatTest {

    /** A clock the test moves by hand. */
    static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-16T12:00:00.123456789Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final TestUsers users = new TestUsers();
    private final TestClock clock = new TestClock();
    private final UUID alice = users.add("alice");
    private final UUID bob = users.add("bob");
    private final UUID bobby = users.add("bobby");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    DataSourceTransactionManagerAutoConfiguration.class, TransactionAutoConfiguration.class,
                    JdbcTemplateAutoConfiguration.class, JdbcClientAutoConfiguration.class,
                    FlywayAutoConfiguration.class, ModuleMigrationsAutoConfiguration.class,
                    WebBasicsAutoConfiguration.class, ChatAutoConfiguration.class))
            .withBean(UserDirectory.class, () -> users)
            .withBean(Clock.class, () -> clock)
            .withPropertyValues("spring.datasource.username=" + TestDatabases.POSTGRES.getUsername(),
                    "spring.datasource.password=" + TestDatabases.POSTGRES.getPassword(),
                    "chat.max-length=20", "chat.burst-messages=2", "chat.burst-window=10s", "chat.history-size=3",
                    "chat.history-window=1h", "chat.retention=1d", "chat.max-mutes=1");

    private void run(BiConsumer<AssertableApplicationContext, Chat> test) {
        run(runner, test);
    }

    private void run(ApplicationContextRunner r, BiConsumer<AssertableApplicationContext, Chat> test) {
        r.withPropertyValues("spring.datasource.url=" + TestDatabases.newDatabaseUrl()).run(context -> {
            assertThat(context).hasNotFailed();
            test.accept(context, context.getBean(Chat.class));
        });
    }

    @Test
    void theModuleBringsItsOwnTables() {
        run((context, chat) -> {
            JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
            assertThat(jdbc.sql("SELECT version FROM flyway_chat_history WHERE type = 'SQL'")
                    .query(String.class).list()).containsExactly("1");
            assertThat(chat.recent("lobby")).isEmpty();
        });
    }

    @Test
    void sendThenReadBackWithNamesFromTheDirectory() {
        run((context, chat) -> {
            ChatMessage sent = chat.send("table-7", alice, "  nice hand  ");
            assertThat(sent.room()).isEqualTo("table-7");
            assertThat(sent.username()).isEqualTo("alice");
            assertThat(sent.avatar()).isEqualTo("AVATAR_ALICE");
            assertThat(sent.text()).isEqualTo("nice hand");
            assertThat(sent.sentAt()).isEqualTo(Instant.parse("2026-12-16T12:00:00.123456Z"));

            assertThat(chat.recent("table-7")).containsExactly(sent);
            assertThat(chat.recent("table-8")).isEmpty();
        });
    }

    @Test
    void masksSwearWordsAndChecksLength() {
        run((context, chat) -> {
            assertThat(chat.send("r", alice, "what the fuck").text()).isEqualTo("what the ****");
            assertThatThrownBy(() -> chat.send("r", alice, "   ")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> chat.send("r", alice, "x".repeat(21)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("20");
            assertThatThrownBy(() -> chat.send("", alice, "hi")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> chat.send("r".repeat(65), alice, "hi"))
                    .isInstanceOf(IllegalArgumentException.class);
        });
    }

    @Test
    void tooManyMessagesInTheWindowAreRefused() {
        run((context, chat) -> {
            chat.send("r", alice, "one");
            chat.send("r", alice, "two");
            assertThatThrownBy(() -> chat.send("r", alice, "three")).isInstanceOf(NotAllowedException.class)
                    .hasMessageStartingWith("Slow down");
            chat.send("r", bob, "bob is fine");
            clock.advance(Duration.ofSeconds(11));
            chat.send("r", alice, "three");
        });
    }

    @Test
    void historyKeepsTheLatestWithinTheWindowOldestFirst() {
        run((context, chat) -> {
            chat.send("r", alice, "old");
            clock.advance(Duration.ofMinutes(61));
            for (String text : new String[] {"a", "b", "c", "d"}) {
                clock.advance(Duration.ofMinutes(1));
                chat.send("r", text.equals("b") ? bob : bobby, text);
            }
            assertThat(chat.recent("r")).extracting(ChatMessage::text).containsExactly("b", "c", "d");
        });
    }

    @Test
    void deletedAccountsShowAsDeletedPlayerAndCantWrite() {
        run((context, chat) -> {
            chat.send("r", bob, "hi");
            users.delete(bob);
            assertThat(chat.recent("r")).singleElement().satisfies(m -> {
                assertThat(m.username()).isEqualTo(DirectoryUser.DELETED_NAME);
                assertThat(m.avatar()).isNull();
            });
            assertThatThrownBy(() -> chat.send("r", bob, "again")).isInstanceOf(NotAllowedException.class);
            assertThatThrownBy(() -> chat.send("r", UUID.randomUUID(), "who"))
                    .isInstanceOf(NotAllowedException.class);
        });
    }

    @Test
    void purgeDeletesMessagesPastRetention() {
        run((context, chat) -> {
            chat.send("r", alice, "old");
            clock.advance(Duration.ofHours(25));
            chat.send("r", bob, "new");
            chat.purge();
            JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
            assertThat(jdbc.sql("SELECT text FROM chat_messages").query(String.class).list()).containsExactly("new");
        });
    }

    @Test
    void theAppsRoomAccessDecidesWhoWrites() {
        ChatRoomAccess seatedOnly = (room, userId) -> {
            if (!userId.equals(alice)) {
                throw new NotAllowedException("Take a seat to chat");
            }
        };
        run(runner.withBean(ChatRoomAccess.class, () -> seatedOnly), (context, chat) -> {
            chat.send("r", alice, "hi");
            assertThatThrownBy(() -> chat.send("r", bob, "hi")).isInstanceOf(NotAllowedException.class)
                    .hasMessage("Take a seat to chat");
        });
    }

    @Test
    void muteListSearchUnmute() {
        run((context, chat) -> {
            ChatMutes mutes = context.getBean(ChatMutes.class);
            mutes.mute(alice, " BOB ");
            mutes.mute(alice, "bob");
            assertThat(mutes.list(alice)).singleElement().satisfies(m -> {
                assertThat(m.username()).isEqualTo("bob");
                assertThat(m.avatar()).isEqualTo("AVATAR_BOB");
            });
            assertThat(mutes.search(alice, "bo")).extracting(ChatMutes.Found::username, ChatMutes.Found::muted)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("bob", true),
                            org.assertj.core.groups.Tuple.tuple("bobby", false));
            assertThatThrownBy(() -> mutes.mute(alice, "bobby")).isInstanceOf(NotAllowedException.class);
            assertThatThrownBy(() -> mutes.mute(alice, "alice")).isInstanceOf(InvalidFieldException.class);
            assertThatThrownBy(() -> mutes.mute(alice, "nobody")).isInstanceOf(NoSuchElementException.class);
            assertThatThrownBy(() -> mutes.search(alice, "b")).isInstanceOf(InvalidFieldException.class);
            mutes.unmute(alice, "bob");
            mutes.unmute(alice, "bob");
            assertThat(mutes.list(alice)).isEmpty();
        });
    }

    @Test
    void deletingAnAccountRemovesItsMutesBothWays() {
        run((context, chat) -> {
            ChatMutes mutes = context.getBean(ChatMutes.class);
            mutes.mute(alice, "bob");
            mutes.mute(bob, "alice");
            mutes.mute(bobby, "alice");
            context.publishEvent(new AccountDeletedEvent(alice, clock.instant()));
            JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
            assertThat(jdbc.sql("SELECT count(*) FROM chat_mutes").query(Integer.class).single()).isZero();
        });
    }

    @Test
    void theAppCanTurnTheRestApiOff() {
        run(runner.withPropertyValues("chat.web=false"), (context, chat) ->
                assertThat(context).doesNotHaveBean(io.github.sanathupadhya.chat.web.MuteController.class));
    }
}
