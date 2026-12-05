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

/** The table manager against a real database, with a stake level of its own (3 seats). */
@SpringBootTest
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h"
})
class TableManagerTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired UserRepository users;
    @Autowired TableService tables;
    @Autowired TableClaimer claimer;

    private String levelId;
    private static final Speed NORMAL = new Speed("normal", "Normal", null, null);

    private Level level;
    private TableManager manager;
    private final List<UUID> createdUsers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        levelId = "t-" + UUID.randomUUID().toString().substring(0, 8);
        level = new Level(levelId, "Test " + levelId, 3, 5, 10, 0, 100, 1000, 1, 3);
        manager = managerOn("node-" + UUID.randomUUID(), Duration.ZERO);
        jdbc.sql("DELETE FROM cluster_roles").update();
    }

    private TableManager managerOn(String node, Duration emptyCloseAfter) {
        return new TableManager(jdbc, tx, new PublicTableProperties(false, Duration.ofSeconds(10), emptyCloseAfter,
                List.of(level), null), new ClusterProperties(node, null, null, null, false));
    }

    @AfterEach
    void cleanUp() {
        List<Long> ids = jdbc.sql("SELECT id FROM poker_tables WHERE stake_level = :l").param("l", levelId)
                .query(Long.class).list();
        ids.forEach(tables::close);
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM table_seats WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM chip_transactions WHERE table_id IN (:t)").param("t", ids).update();
            jdbc.sql("DELETE FROM poker_tables WHERE id IN (:t)").param("t", ids).update();
        }
        if (!createdUsers.isEmpty()) {
            jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", createdUsers).update();
        }
        jdbc.sql("DELETE FROM cluster_roles").update();
    }

    @Test
    void opensTheLevelsMinimumWithItsSettings() {
        manager.manage();
        List<TableManager.TableLoad> open = manager.load(levelId, "normal");
        assertThat(open).hasSize(1);
        String name = jdbc.sql("SELECT name FROM poker_tables WHERE id = :t").param("t", open.getFirst().id())
                .query(String.class).single();
        assertThat(name).isEqualTo(level.name());

        manager.manage();
        assertThat(manager.load(levelId, "normal")).hasSize(1).first().extracting(TableManager.TableLoad::seats).isEqualTo(3);
    }

    @Test
    void keepsTablesAtEverySpeed() {
        Speed turbo = new Speed("turbo", "Turbo", Duration.ofSeconds(15), Duration.ofSeconds(20));
        TableManager speedy = new TableManager(jdbc, tx, new PublicTableProperties(false, Duration.ofSeconds(10),
                Duration.ZERO, List.of(level), List.of(NORMAL, turbo)),
                new ClusterProperties("node-" + UUID.randomUUID(), null, null, null, false));
        speedy.manage();

        assertThat(speedy.load(levelId, "normal")).hasSize(1);
        List<TableManager.TableLoad> fast = speedy.load(levelId, "turbo");
        assertThat(fast).hasSize(1);
        var row = jdbc.sql("SELECT name, action_timeout_ms, time_bank_ms FROM poker_tables WHERE id = :t")
                .param("t", fast.getFirst().id())
                .query((rs, i) -> List.of(rs.getString(1), rs.getLong(2), rs.getLong(3))).single();
        assertThat(row).containsExactly(level.name() + " Turbo", 15_000L, 20_000L);

        speedy.open(level, turbo);
        String second = jdbc.sql("SELECT name FROM poker_tables WHERE stake_level = :l AND speed = 'turbo' ORDER BY id DESC LIMIT 1")
                .param("l", levelId).query(String.class).single();
        assertThat(second).isEqualTo(level.name() + " Turbo 2");
    }

    @Test
    void opensAnotherTableOnceEveryTableHasAtMostOneFreeSeat() {
        manager.manage();
        long first = manager.load(levelId, "normal").getFirst().id();
        seat(first, 0);
        manager.manage();
        assertThat(manager.load(levelId, "normal")).hasSize(1);

        seat(first, 1); // 1 of 3 seats left
        manager.manage();
        List<TableManager.TableLoad> open = manager.load(levelId, "normal");
        assertThat(open).hasSize(2);
        String second = jdbc.sql("SELECT name FROM poker_tables WHERE id = :t").param("t", open.get(1).id())
                .query(String.class).single();
        assertThat(second).isEqualTo(level.name() + " 2");

        manager.manage(); // the new table has room: nothing more
        assertThat(manager.load(levelId, "normal")).hasSize(2);
    }

    @Test
    void neverOpensMoreThanTheLevelsMaximum() {
        manager.manage();
        for (int i = 0; i < 5; i++) {
            for (TableManager.TableLoad t : manager.load(levelId, "normal")) {
                if (t.seated() < 2) {
                    seat(t.id(), 0);
                    seat(t.id(), 1);
                }
            }
            manager.manage();
        }
        assertThat(manager.load(levelId, "normal")).hasSize(3);
    }

    @Test
    void closesExtraTablesOnceEmptyKeepingTheMinimum() {
        manager.manage();
        long first = manager.load(levelId, "normal").getFirst().id();
        seat(first, 0);
        UUID second = seat(first, 1);
        manager.manage();
        long extra = manager.load(levelId, "normal").get(1).id();

        // The second player leaves: the first table has room again and the extra one is empty.
        jdbc.sql("DELETE FROM table_seats WHERE user_id = :u").param("u", second).update();
        manager.manage(); // notes that it is empty...
        manager.manage(); // ...and closes it (empty-close-after is 0 here)
        assertThat(manager.load(levelId, "normal")).extracting(TableManager.TableLoad::id).containsExactly(first);
        assertThat(status(extra)).isEqualTo("CLOSED");

        // The last table stays even when empty: it is the level's minimum.
        jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", first).update();
        manager.manage();
        manager.manage();
        assertThat(manager.load(levelId, "normal")).hasSize(1);
    }

    @Test
    void anEmptyTableWaitsBeforeClosing() {
        TableManager patient = managerOn("node-" + UUID.randomUUID(), Duration.ofMinutes(10));
        patient.manage();
        long first = patient.load(levelId, "normal").getFirst().id();
        patient.open(level, NORMAL);
        patient.manage();
        patient.manage();
        assertThat(patient.load(levelId, "normal")).hasSize(2);

        jdbc.sql("UPDATE poker_tables SET empty_since = now() - interval '11 minutes' WHERE stake_level = :l")
                .param("l", levelId).update();
        patient.manage();
        assertThat(patient.load(levelId, "normal")).extracting(TableManager.TableLoad::id).containsExactly(first);
    }

    @Test
    void aTableWithSomeoneSeatedIsNotClosed() {
        manager.manage();
        long table = manager.load(levelId, "normal").getFirst().id();
        seat(table, 0);
        assertThat(manager.close(table)).isFalse();
        assertThat(status(table)).isEqualTo("OPEN");
    }

    @Test
    void oneServerAtATimeManagesTheTables() {
        TableManager other = managerOn("node-" + UUID.randomUUID(), Duration.ZERO);
        assertThat(manager.claimRole()).isTrue();
        assertThat(other.claimRole()).isFalse();
        assertThat(manager.claimRole()).isTrue();

        jdbc.sql("UPDATE cluster_roles SET expires_at = now() - interval '1 second'").update();
        assertThat(other.claimRole()).isTrue();
        assertThat(manager.claimRole()).isFalse();
    }

    @Test
    void aClosedTableStopsWhereItRunsAndTakesNoBuyIns() {
        manager.manage();
        long table = manager.load(levelId, "normal").getFirst().id();
        tables.open(table);
        UUID user = createUser();
        jdbc.sql("UPDATE poker_tables SET status = 'CLOSED' WHERE id = :t").param("t", table).update();

        assertThatThrownBy(() -> tables.sitDown(table, user, 0, 100))
                .isInstanceOf(IllegalActionException.class).hasMessage("This table has closed");
        assertThat(users.findById(user).orElseThrow().getChipBalance()).isEqualTo(10_000);

        claimer.tick();
        assertThat(tables.runningTables()).doesNotContain(table);
    }

    @Test
    void closesPrivateTablesNobodySatAtForLong() {
        UUID host = createUser();
        TableManager quick = new TableManager(jdbc, tx, new PublicTableProperties(false, Duration.ofSeconds(10),
                Duration.ofHours(1), List.of(), null), new PrivateTableProperties(Duration.ZERO, null, null, null, null, null),
                new ClusterProperties("node-" + UUID.randomUUID(), null, null, null, false));
        long empty = privateTable(host);
        long busy = privateTable(createUser());
        UUID player = seat(busy, 0);
        try {
            quick.manage(); // notes when each became empty
            quick.manage();
            assertThat(status(empty)).isEqualTo("CLOSED");
            assertThat(status(busy)).isEqualTo("OPEN");
        } finally {
            jdbc.sql("DELETE FROM table_seats WHERE user_id = :u").param("u", player).update();
            jdbc.sql("DELETE FROM poker_tables WHERE id IN (:t)").param("t", List.of(empty, busy)).update();
        }
    }

    private long privateTable(UUID host) {
        return jdbc.sql("""
                INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, ante, min_buy_in, max_buy_in,
                                          host_user_id)
                VALUES ('Friends', 6, 5, 10, 0, 100, 1000, :h) RETURNING id
                """).param("h", host).query(Long.class).single();
    }

    private UUID seat(long tableId, int seat) {
        UUID user = createUser();
        jdbc.sql("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (:t, :s, :u, 100)")
                .param("t", tableId).param("s", seat).param("u", user).update();
        return user;
    }

    private UUID createUser() {
        String name = "m" + UUID.randomUUID().toString().substring(0, 8);
        UUID id = tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(10_000);
            return users.save(user).getId();
        });
        createdUsers.add(id);
        return id;
    }

    private String status(long tableId) {
        return jdbc.sql("SELECT status FROM poker_tables WHERE id = :t").param("t", tableId).query(String.class).single();
    }
}
