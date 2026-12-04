package com.poker.holdem.table;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
import com.poker.holdem.table.PublicTableProperties.Level;
import com.poker.holdem.table.PublicTableProperties.Speed;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Finding a seat at a stake level, with a level of its own (3 seats, at most 2 tables). */
@SpringBootTest
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h"
})
class PublicTablesTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    @Autowired JdbcClient jdbc;
    @Autowired com.poker.holdem.table.api.TableGateway gateway;
    @Autowired TransactionTemplate tx;
    @Autowired UserRepository users;
    @Autowired TableService tables;

    private String levelId;
    private static final Speed NORMAL = new Speed("normal", "Normal", null, null);

    private Level level;
    private TableManager manager;
    private PublicTables publicTables;
    private final List<UUID> createdUsers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        levelId = "p-" + UUID.randomUUID().toString().substring(0, 8);
        level = new Level(levelId, "Play " + levelId, 3, 5, 10, 0, 100, 1000, 1, 2);
        PublicTableProperties props = new PublicTableProperties(false, Duration.ofSeconds(10), Duration.ofMinutes(10),
                List.of(level), null);
        manager = new TableManager(jdbc, tx, props, new ClusterProperties("node-" + UUID.randomUUID(), null, null,
                null, false));
        publicTables = new PublicTables(props, tables, manager, jdbc, Duration.ofMillis(100));
    }

    @AfterEach
    void cleanUp() {
        List<Long> ids = jdbc.sql("SELECT id FROM poker_tables WHERE stake_level = :l").param("l", levelId)
                .query(Long.class).list();
        ids.forEach(tables::close);
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM table_commands WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM hands WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM table_seats WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM chip_transactions WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM poker_tables WHERE id IN (:t)").param("t", ids).update();
        }
        if (!createdUsers.isEmpty()) {
            jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", createdUsers).update();
        }
    }

    @Test
    void levelsListTheirOpenTables() {
        long first = manager.open(level, NORMAL);
        tables.open(first);
        long second = manager.open(level, NORMAL);
        tables.open(second);

        PublicTables.LevelSummary summary = publicTables.levels().getFirst();
        assertThat(summary.level().id()).isEqualTo(levelId);
        assertThat(summary.tables()).extracting(t -> t.info().getId()).containsExactly(first, second);
    }

    @Test
    void playPicksTheBusiestRunningTableWithAFreeSeat() {
        long quiet = manager.open(level, NORMAL);
        long busy = manager.open(level, NORMAL);
        long notRunning = manager.open(level, NORMAL);
        tables.open(quiet);
        tables.open(busy);
        seat(busy, 0);
        seat(notRunning, 0);
        seat(notRunning, 1);

        assertThat(publicTables.tableFor(levelId, null, createUser())).isEqualTo(busy);

        seat(busy, 1);
        seat(busy, 2); // full now
        assertThat(publicTables.tableFor(levelId, null, createUser())).isEqualTo(quiet);
    }

    @Test
    void playSendsAPlayerBackToTheTableTheySitAt() {
        long first = manager.open(level, NORMAL);
        long second = manager.open(level, NORMAL);
        UUID player = seat(second, 0);
        seat(first, 0);
        seat(first, 1);

        assertThat(publicTables.tableFor(levelId, null, player)).isEqualTo(second);
    }

    @Test
    void playOpensATableWhenEveryTableIsFullUpToTheLevelsMaximum() {
        long first = manager.open(level, NORMAL);
        for (int s = 0; s < 3; s++) {
            seat(first, s);
        }
        long opened = publicTables.tableFor(levelId, null, createUser());
        assertThat(opened).isNotEqualTo(first);
        assertThat(manager.load(levelId, "normal")).hasSize(2);

        for (int s = 0; s < 3; s++) {
            seat(opened, s);
        }
        assertThatThrownBy(() -> publicTables.tableFor(levelId, null, createUser()))
                .isInstanceOf(IllegalActionException.class);
    }

    @Test
    void playAtASpeedOnlyUsesTablesAtThatSpeedWithTheirOwnClock() {
        Speed turbo = new Speed("turbo", "Turbo", Duration.ofSeconds(15), Duration.ofSeconds(20));
        PublicTableProperties props = new PublicTableProperties(false, Duration.ofSeconds(10), Duration.ofMinutes(10),
                List.of(level), List.of(NORMAL, turbo));
        TableManager speedy = new TableManager(jdbc, tx, props, new ClusterProperties("node-" + UUID.randomUUID(),
                null, null, null, false));
        PublicTables play = new PublicTables(props, tables, speedy, jdbc, Duration.ofMillis(100));
        long normal = speedy.open(level, NORMAL);
        tables.open(normal);
        seat(normal, 0);

        assertThat(play.tableFor(levelId, null, createUser())).isEqualTo(normal);
        long fast = play.tableFor(levelId, "turbo", createUser());
        assertThat(fast).isNotEqualTo(normal);
        assertThat(speedy.load(levelId, "turbo")).extracting(TableManager.TableLoad::id).containsExactly(fast);

        tables.open(fast);
        var info = tables.info(fast);
        assertThat(info.getName()).isEqualTo(level.name() + " Turbo");
        assertThat(info.getSpeed()).isEqualTo("turbo");
        assertThat(tables.clockOf(info).actionTimeout()).isEqualTo(Duration.ofSeconds(15));
        assertThat(tables.clockOf(info).timeBank()).isEqualTo(Duration.ofSeconds(20));
        assertThat(tables.clockOf(tables.info(normal)).actionTimeout())
                .isEqualTo(TableRuntimeProperties.defaults().actionTimeout());
        assertThatThrownBy(() -> play.tableFor(levelId, "glacial", createUser()))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void playDealsThePlayerInWithTheMaximumBuyInOnce() {
        var dealer = new com.poker.holdem.table.api.PlayDealer(publicTables, gateway);
        long table = manager.open(level, NORMAL);
        tables.open(table);
        UUID player = createUser();

        assertThat(dealer.play(levelId, null, player)).isEqualTo(table);
        assertThat(publicTables.seatedAt(table, player)).isTrue();
        assertThat(balance(player)).isEqualTo(10_000 - level.maxBuyIn());

        assertThat(dealer.play(levelId, null, player)).isEqualTo(table);
        assertThat(balance(player)).isEqualTo(10_000 - level.maxBuyIn());
    }

    @Test
    void playBuysInWithTheWholeBalanceWhenItIsBelowTheMaximum() {
        var dealer = new com.poker.holdem.table.api.PlayDealer(publicTables, gateway);
        long table = manager.open(level, NORMAL);
        tables.open(table);
        UUID modest = createUser();
        jdbc.sql("UPDATE users SET chip_balance = 300 WHERE id = :u").param("u", modest).update();
        UUID broke = createUser();
        jdbc.sql("UPDATE users SET chip_balance = 50 WHERE id = :u").param("u", broke).update();

        assertThat(dealer.play(levelId, null, modest)).isEqualTo(table);
        assertThat(balance(modest)).isZero();
        assertThatThrownBy(() -> dealer.play(levelId, null, broke))
                .isInstanceOf(IllegalActionException.class).hasMessageContaining("at least 100 chips");
        assertThat(publicTables.seatedAt(table, broke)).isFalse();
    }

    private long balance(UUID user) {
        return jdbc.sql("SELECT chip_balance FROM users WHERE id = :u").param("u", user).query(Long.class).single();
    }

    @Test
    void anUnknownLevelIsNotFound() {
        assertThatThrownBy(() -> publicTables.tableFor("nope", null, createUser())).isInstanceOf(NoSuchElementException.class);
    }

    private UUID seat(long tableId, int seat) {
        UUID user = createUser();
        jdbc.sql("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (:t, :s, :u, 100)")
                .param("t", tableId).param("s", seat).param("u", user).update();
        return user;
    }

    private UUID createUser() {
        String name = "q" + UUID.randomUUID().toString().substring(0, 8);
        UUID id = tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(10_000);
            return users.save(user).getId();
        });
        createdUsers.add(id);
        return id;
    }
}
