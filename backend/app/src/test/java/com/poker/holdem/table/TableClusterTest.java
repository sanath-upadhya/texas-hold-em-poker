package com.poker.holdem.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.logging.GameEventLog;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.TableSeatRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
import java.time.Clock;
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

/**
 * Two servers sharing one database: the app's own {@link TableService} is server A, and the test
 * builds server B from the same parts with its own node id. Covers taking over a table whose
 * server died (replaying the running hand), and the old server being unable to write after that.
 */
@SpringBootTest
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.action-timeout=1h"
})
class TableClusterTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    @Autowired TableService serverA;
    @Autowired TableLeases leasesA;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired TableSeatRepository seats;
    @Autowired ChipTransactionRepository transactions;
    @Autowired HandRepository hands;
    @Autowired CommandLog commandLog;
    @Autowired TableTimers timers;
    @Autowired BotPolicy botPolicy;
    @Autowired TableRuntimeProperties runtime;
    @Autowired Clock clock;
    @Autowired TransactionTemplate tx;
    @Autowired GameEventLog gameLog;
    @Autowired JdbcClient jdbc;

    private TableLeases leasesB;
    private TableService serverB;
    private long tableId;
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        leasesB = new TableLeases(jdbc, new ClusterProperties("node-b-" + UUID.randomUUID(), null, null, null, false));
        JpaTablePersistence persistenceB = new JpaTablePersistence(commandLog, hands, tables, seats, users, tx,
                gameLog, leasesB);
        serverB = new TableService(tables, seats, users, transactions, hands, commandLog, persistenceB, timers,
                botPolicy, runtime, clock, tx, gameLog, leasesB);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix);
        bob = createUser("bob" + suffix);
        tableId = tables.save(new PokerTableEntity("Cluster " + suffix, 6, 5, 10, 0, 100, 1000)).getId();
        serverA.open(tableId);
    }

    @AfterEach
    void cleanUp() {
        serverA.close(tableId);
        serverB.close(tableId);
        jdbc.sql("DELETE FROM table_commands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM hands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM chip_transactions WHERE user_id IN (:u)").param("u", List.of(alice, bob)).update();
        jdbc.sql("DELETE FROM poker_tables WHERE id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", List.of(alice, bob)).update();
    }

    @Test
    void aTableRunsOnOneServerAtATime() {
        assertThrows(IllegalStateException.class, () -> serverB.open(tableId));
        assertFalse(leasesB.claimable(1000).contains(tableId));

        serverA.close(tableId); // a graceful stop gives the table up at once
        assertTrue(leasesB.claimable(1000).contains(tableId));
        serverB.open(tableId);
        assertEquals(epoch(), leasesB.epoch(tableId).orElseThrow());
        assertEquals(leasesB.nodeId(), owner());
    }

    @Test
    void anotherServerTakesOverADeadServersHandAndTheOldOneCannotWrite() {
        serverA.sitDown(tableId, alice, 0, 500);
        serverA.sitDown(tableId, bob, 1, 500);
        startHand(serverA);
        serverA.act(tableId, alice, ActionType.CALL, 0); // alice has the button heads-up
        TableView aliceBefore = serverA.view(tableId, alice);
        long epochA = epoch();

        // Server A stops renewing (paused or cut off): its lease runs out and B claims the table.
        expireLease();
        assertTrue(leasesB.claimable(1000).contains(tableId));
        serverB.open(tableId);
        assertEquals(epochA + 1, epoch());
        assertEquals(aliceBefore, serverB.view(tableId, alice), "B rebuilt the running hand from the log");

        // A wakes up and tries to carry on: the write is refused and A drops the table.
        assertThrows(LeaseLostException.class, () -> serverA.act(tableId, bob, ActionType.CHECK, 0));
        awaitDropped(serverA);
        assertEquals(2, count("SELECT count(*) FROM table_commands WHERE table_id = :t"), "A's check wasn't saved");

        // The hand goes on at B.
        serverB.act(tableId, bob, ActionType.CHECK, 0);
        assertEquals(3, serverB.view(tableId, null).board().size());
    }

    @Test
    void aServerThatLostATableNoticesOnRenewal() {
        expireLease();
        serverB.open(tableId);

        assertEquals(java.util.Set.of(tableId), leasesA.renew());
        awaitDropped(serverA);
        assertThrows(NoSuchElementException.class, () -> serverA.view(tableId, null));
        assertEquals(java.util.Set.of(), leasesB.renew(), "B keeps it");
    }

    @Test
    void aBuyInAtALostTableMovesNoChips() {
        expireLease();
        serverB.open(tableId);

        assertThrows(LeaseLostException.class, () -> serverA.sitDown(tableId, alice, 0, 500));
        assertEquals(10_000, users.findById(alice).orElseThrow().getChipBalance());
        assertEquals(0, count("SELECT count(*) FROM table_seats WHERE table_id = :t"));
    }

    @Test
    void aRestartedServerLetsItsOldLeasesGoAtOnce() {
        // Server B "crashes" holding the table, then comes back under the same node id.
        serverA.close(tableId);
        serverB.open(tableId);
        TableLeases restarted = new TableLeases(jdbc,
                new ClusterProperties(leasesB.nodeId(), null, null, null, false));

        assertEquals(1, restarted.releaseLeftovers());
        assertTrue(restarted.claim(tableId).isPresent(), "no need to wait for the lease to run out");
    }

    @Test
    void aHandedOffTableFinishesItsHandThenMovesWithItsSeats() throws Exception {
        serverA.sitDown(tableId, alice, 0, 500);
        serverA.sitDown(tableId, bob, 1, 500);
        startHand(serverA);

        var handedOff = serverA.handOff(tableId);
        assertEquals(1, serverA.handoffsInProgress());
        assertFalse(serverA.quietestTables().contains(tableId), "not picked twice");
        Thread.sleep(200);
        assertFalse(handedOff.isDone(), "waits for the running hand");
        assertFalse(leasesB.claimable(1000).contains(tableId));

        serverA.act(tableId, alice, ActionType.FOLD, 0); // alice has the button heads-up
        handedOff.get(5, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse(serverA.runningTables().contains(tableId));
        assertEquals(0, count("SELECT count(*) FROM table_commands WHERE table_id = :t"), "no hand left to replay");

        assertTrue(leasesB.claimable(1000).contains(tableId), "released at once");
        serverB.open(tableId);
        TableView atB = serverB.view(tableId, null);
        assertEquals(1, atB.handNumber());
        assertEquals(List.of(495L, 505L), atB.seats().stream().map(TableView.SeatView::stack).toList());
    }

    @Test
    void onShutdownTablesStillMidHandMoveAnyway() {
        serverA.sitDown(tableId, alice, 0, 500);
        serverA.sitDown(tableId, bob, 1, 500);
        startHand(serverA);
        serverA.act(tableId, alice, ActionType.CALL, 0);
        TableView before = serverA.view(tableId, alice);

        serverA.handOffAll(Duration.ofMillis(200));
        assertFalse(serverA.runningTables().contains(tableId));
        serverB.open(tableId);
        assertEquals(before, serverB.view(tableId, alice), "B replays the hand");
    }

    @Test
    void heartbeatsRecordEachServer() {
        leasesB.heartbeat(7, 100);
        assertEquals(7, jdbc.sql("SELECT table_count FROM server_nodes WHERE node_id = :n")
                .param("n", leasesB.nodeId()).query(Integer.class).single());
        leasesB.leave();
        assertEquals(0, jdbc.sql("SELECT count(*) FROM server_nodes WHERE node_id = :n")
                .param("n", leasesB.nodeId()).query(Long.class).single());
    }

    private void expireLease() {
        jdbc.sql("UPDATE table_leases SET expires_at = now() - interval '1 second' WHERE table_id = :t")
                .param("t", tableId).update();
    }

    private long epoch() {
        return jdbc.sql("SELECT epoch FROM table_leases WHERE table_id = :t").param("t", tableId)
                .query(Long.class).single();
    }

    private String owner() {
        return jdbc.sql("SELECT owner_node FROM table_leases WHERE table_id = :t").param("t", tableId)
                .query(String.class).single();
    }

    private void awaitDropped(TableService server) {
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (server.runningTables().contains(tableId)) {
            if (System.nanoTime() > until) {
                throw new AssertionError("table was not dropped");
            }
            Thread.onSpinWait();
        }
    }

    private void startHand(TableService server) {
        Deck deck = new Deck();
        List<Card> cards = new ArrayList<>();
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        server.actor(tableId).submit(new StartHand(cards)).join();
    }

    private UUID createUser(String name) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(10_000);
            return users.save(user).getId();
        });
    }

    private long count(String sql) {
        return jdbc.sql(sql).param("t", tableId).query(Long.class).single();
    }
}
