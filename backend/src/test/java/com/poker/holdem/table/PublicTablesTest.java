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
    @Autowired TransactionTemplate tx;
    @Autowired UserRepository users;
    @Autowired TableService tables;

    private String levelId;
    private Level level;
    private TableManager manager;
    private PublicTables publicTables;
    private final List<UUID> createdUsers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        levelId = "p-" + UUID.randomUUID().toString().substring(0, 8);
        level = new Level(levelId, "Play " + levelId, 3, 5, 10, 0, 100, 1000, 1, 2);
        PublicTableProperties props = new PublicTableProperties(false, Duration.ofSeconds(10), Duration.ofMinutes(10),
                List.of(level));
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
            jdbc.sql("DELETE FROM table_seats WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM poker_tables WHERE id IN (:t)").param("t", ids).update();
        }
        if (!createdUsers.isEmpty()) {
            jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", createdUsers).update();
        }
    }

    @Test
    void levelsListTheirOpenTables() {
        long first = manager.open(level);
        tables.open(first);
        long second = manager.open(level);
        tables.open(second);

        PublicTables.LevelSummary summary = publicTables.levels().getFirst();
        assertThat(summary.level().id()).isEqualTo(levelId);
        assertThat(summary.tables()).extracting(t -> t.info().getId()).containsExactly(first, second);
    }

    @Test
    void playPicksTheBusiestRunningTableWithAFreeSeat() {
        long quiet = manager.open(level);
        long busy = manager.open(level);
        long notRunning = manager.open(level);
        tables.open(quiet);
        tables.open(busy);
        seat(busy, 0);
        seat(notRunning, 0);
        seat(notRunning, 1);

        assertThat(publicTables.tableFor(levelId, createUser())).isEqualTo(busy);

        seat(busy, 1);
        seat(busy, 2); // full now
        assertThat(publicTables.tableFor(levelId, createUser())).isEqualTo(quiet);
    }

    @Test
    void playSendsAPlayerBackToTheTableTheySitAt() {
        long first = manager.open(level);
        long second = manager.open(level);
        UUID player = seat(second, 0);
        seat(first, 0);
        seat(first, 1);

        assertThat(publicTables.tableFor(levelId, player)).isEqualTo(second);
    }

    @Test
    void playOpensATableWhenEveryTableIsFullUpToTheLevelsMaximum() {
        long first = manager.open(level);
        for (int s = 0; s < 3; s++) {
            seat(first, s);
        }
        long opened = publicTables.tableFor(levelId, createUser());
        assertThat(opened).isNotEqualTo(first);
        assertThat(manager.load(levelId)).hasSize(2);

        for (int s = 0; s < 3; s++) {
            seat(opened, s);
        }
        assertThatThrownBy(() -> publicTables.tableFor(levelId, createUser()))
                .isInstanceOf(IllegalActionException.class);
    }

    @Test
    void anUnknownLevelIsNotFound() {
        assertThatThrownBy(() -> publicTables.tableFor("nope", createUser())).isInstanceOf(NoSuchElementException.class);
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
