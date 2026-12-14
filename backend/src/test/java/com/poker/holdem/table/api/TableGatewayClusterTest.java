package com.poker.holdem.table.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.coach.PracticeHandHistory;
import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.engine.TableEvent;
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
import com.poker.holdem.support.SharedValkey;
import com.poker.holdem.support.TestMailConfig;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.ClusterProperties;
import com.poker.holdem.table.CommandLog;
import com.poker.holdem.table.JpaTablePersistence;
import com.poker.holdem.table.PublicTableProperties;
import com.poker.holdem.table.TableActor;
import com.poker.holdem.table.TableLeases;
import com.poker.holdem.table.TableRuntimeProperties;
import com.poker.holdem.table.TableService;
import com.poker.holdem.table.TableTestAccess;
import com.poker.holdem.table.TableTimers;
import com.poker.holdem.table.bus.TableBus;
import com.poker.holdem.table.bus.ValkeyTableBus;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.BotSetup;
import com.poker.holdem.table.bots.model.BotModels;
import com.poker.holdem.table.bots.tuning.BotBrains;
import com.poker.holdem.table.practice.PracticeHandLog;
import com.poker.holdem.table.practice.PracticeProperties;
import com.poker.holdem.table.practice.PracticeRoutes;
import com.poker.holdem.table.practice.PracticeTables;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Two servers on one database and one Valkey. The app is server A; the test builds server B from
 * the same parts with its own node id and bus. Players reach a table through either server, and
 * changes reach both.
 */
@SpringBootTest
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.action-timeout=1h"
})
class TableGatewayClusterTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    @DynamicPropertySource
    static void valkey(DynamicPropertyRegistry registry) {
        registry.add("app.bus.valkey-url", SharedValkey::url);
    }

    @Autowired TableService serverA;
    @Autowired TableGateway gatewayA;
    @Autowired TableBus busA;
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
    @Autowired PracticeTables practiceA;
    @Autowired PracticeHandLog practiceHandLog;
    @Autowired PracticeHandHistory practiceHandHistory;
    @Autowired BotBrains botBrains;
    @Autowired BotModels botModels;
    @Autowired PublicTableProperties publicTables;
    @Autowired ScheduledExecutorService timerExecutor;

    private final JsonMapper json = JsonMapper.builder().build();
    private TableService serverB;
    private ValkeyTableBus busB;
    private TableGateway gatewayB;
    private PracticeTables practiceB;
    private long tableId;
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        ClusterProperties propsB = new ClusterProperties("node-b-" + UUID.randomUUID(), null, null, null, false);
        TableLeases leasesB = new TableLeases(jdbc, propsB);
        JpaTablePersistence persistenceB = new JpaTablePersistence(commandLog, hands, tables, seats, users, tx,
                gameLog, leasesB);
        serverB = new TableService(tables, seats, users, transactions, hands, commandLog, persistenceB, timers,
                botPolicy, runtime, clock, tx, gameLog, leasesB);
        busB = new ValkeyTableBus(SharedValkey.url(), propsB.nodeId());
        PracticeRoutes routesB = new PracticeRoutes(jdbc);
        practiceB = new PracticeTables(routesB, practiceHandLog, practiceHandHistory, botBrains, botModels, PracticeProperties.defaults(), publicTables, runtime, timers, clock,
                propsB, timerExecutor);
        TableHost hostB = new TableHost(serverB, new TableResponses(serverB, clock, publicTables,
                TableRuntimeProperties.defaults(), practiceB), busB, practiceB);
        gatewayB = new TableGateway(serverB, leasesB, hostB, busB, tables, practiceB, routesB, propsB);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix);
        bob = createUser("bob" + suffix);
        tableId = tables.save(new PokerTableEntity("Gateway " + suffix, 6, 5, 10, 0, 100, 1000)).getId();
        serverA.open(tableId); // the table runs on A
    }

    @AfterEach
    void cleanUp() {
        serverA.close(tableId);
        serverB.close(tableId);
        busB.close();
        jdbc.sql("DELETE FROM table_commands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM hands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM chip_transactions WHERE user_id IN (:u)").param("u", List.of(alice, bob)).update();
        jdbc.sql("DELETE FROM poker_tables WHERE id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", List.of(alice, bob)).update();
    }

    @Test
    void playersOnTheOtherServerSitAndPlayAtATableRunningHere() throws Exception {
        List<String> changesSeenOnB = new CopyOnWriteArrayList<>();
        busB.subscribe(tableId, changesSeenOnB::add);
        Thread.sleep(100);

        TableStateResponse afterSit = gatewayB.sitDown(tableId, alice, 0, 500);
        assertThat(afterSit.yourSeat()).isEqualTo(0);
        assertThat(users.findById(alice).orElseThrow().getChipBalance()).isEqualTo(9_500);
        gatewayA.sitDown(tableId, bob, 1, 500);

        // The rules still apply, and their errors come back as they would locally.
        assertThatThrownBy(() -> gatewayB.sitDown(tableId, alice, 2, 500))
                .isInstanceOf(IllegalActionException.class).hasMessage("Already seated at this table");
        assertThatThrownBy(() -> gatewayB.act(tableId, alice, ActionType.CHECK, 0))
                .isInstanceOf(IllegalActionException.class);

        // Changes made on A reach B, cut per player: alice only sees her own cards.
        await(() -> changesSeenOnB.size() >= 2);
        JsonNode last = json.readTree(changesSeenOnB.getLast());
        assertThat(last.path("players").path(alice.toString()).path("state").path("yourSeat").asInt()).isZero();
        assertThat(last.path("public").path("state").path("yourSeat").asInt()).isEqualTo(-1);
        assertThat(gatewayB.state(tableId, bob).seats()).hasSize(2);
    }

    @Test
    void aPracticeTableOnOneServerIsPlayedThroughTheOther() {
        long practiceId = practiceA.open(alice, "alice", Avatar.FOX, new PracticeTables.Setup("low", null,
                List.of(new BotSetup(BotDifficulty.EASY, 50), new BotSetup(BotDifficulty.EASY, 90))));
        try {
            TableStateResponse state = gatewayB.state(practiceId, alice);
            assertThat(state.practice()).isTrue();
            assertThat(state.yourSeat()).isZero();
            assertThat(state.seats()).hasSize(3);
            assertThatThrownBy(() -> gatewayB.practiceRebuy(practiceId, alice))
                    .isInstanceOf(IllegalActionException.class).hasMessageContaining("already have");
            assertThatThrownBy(() -> gatewayB.state(practiceId, bob))
                    .as("only its player may see a practice table").isInstanceOf(java.util.NoSuchElementException.class);

            gatewayB.endPractice(practiceId, alice);
            assertThat(practiceA.runs(practiceId)).isFalse();
            assertThatThrownBy(() -> gatewayB.state(practiceId, alice))
                    .isInstanceOf(java.util.NoSuchElementException.class);
        } finally {
            practiceA.end(practiceId);
        }
    }

    @Test
    void aPracticeTableWhoseServerStoppedHasEnded() {
        long practiceId = new PracticeRoutes(jdbc).create(alice, "gone-" + UUID.randomUUID());
        assertThatThrownBy(() -> gatewayB.state(practiceId, alice))
                .isInstanceOf(java.util.NoSuchElementException.class).hasMessageContaining("ended");
        assertThat(new PracticeRoutes(jdbc).tableOf(alice)).isEmpty();
    }

    @Test
    void afterAFailoverTheGatewayFindsTheNewServer() {
        gatewayA.sitDown(tableId, alice, 0, 500);
        jdbc.sql("UPDATE table_leases SET expires_at = now() - interval '1 second' WHERE table_id = :t")
                .param("t", tableId).update();
        serverB.open(tableId);

        // A still has the table in memory but no longer owns it; asking through A reaches B.
        TableStateResponse state = gatewayA.sitOut(tableId, alice);
        assertThat(state.yourSeat()).isZero();
        assertThat(state.seats().getFirst().sittingOut()).isTrue();
        assertThat(serverB.runs(tableId)).isTrue();
    }

    @Test
    void anActionThatEndsTheHandIsAnsweredEvenIfTheTableMovesRightAfter() {
        gatewayA.sitDown(tableId, alice, 0, 500);
        gatewayA.sitDown(tableId, bob, 1, 500);
        TableActor actor = TableTestAccess.actor(serverA, tableId);
        startHand();
        // As a handoff does: the moment the hand ends, the table closes here (queued before the
        // server can read the player's view).
        actor.subscribe(update -> {
            if (update.events().stream().anyMatch(e -> e instanceof TableEvent.HandEnded)) {
                actor.close();
            }
        });

        TableStateResponse afterFold = gatewayB.act(tableId, alice, ActionType.FOLD, 0);
        assertThat(afterFold.handNumber()).isEqualTo(1);
        assertThat(afterFold.seats()).extracting(SeatResponse::stack).containsExactly(495L, 505L);
    }

    @Test
    void anActionThatEndsTheHandBeforeAHandoffIsAnswered() throws Exception {
        gatewayA.sitDown(tableId, alice, 0, 500);
        gatewayA.sitDown(tableId, bob, 1, 500);
        startHand();
        var handedOff = serverA.handOff(tableId); // waits for the hand

        TableStateResponse afterFold = gatewayB.act(tableId, alice, ActionType.FOLD, 0);
        assertThat(afterFold.handNumber()).isEqualTo(1);
        assertThat(afterFold.seats()).extracting(SeatResponse::stack).containsExactly(495L, 505L);
        handedOff.get(5, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(serverA.runningTables()).doesNotContain(tableId);
    }

    private void startHand() {
        List<Card> deck = new ArrayList<>();
        Deck cards = new Deck();
        while (cards.remaining() > 0) {
            deck.add(cards.deal());
        }
        TableTestAccess.actor(serverA, tableId).submit(new Command.StartHand(deck)).join();
    }

    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < until) {
            Thread.sleep(10);
        }
    }

    private UUID createUser(String name) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(10_000);
            return users.save(user).getId();
        });
    }
}
