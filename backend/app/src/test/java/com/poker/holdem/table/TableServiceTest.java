package com.poker.holdem.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.MutableClock;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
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

/**
 * Live tables against a real Postgres: chips moving on buy-in and cash-out, finished hands in the
 * history tables, and a running hand rebuilt after the table is closed and opened again.
 *
 * <p>Not transactional: the table's own thread writes in its own transactions, so this test
 * commits real rows and deletes them afterwards. Hands only start when the test starts them.
 */
@SpringBootTest
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.action-timeout=1h"
})
class TableServiceTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    @Autowired TableService service;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;

    private long tableId;
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix, 10_000);
        bob = createUser("bob" + suffix, 10_000);
        tableId = tables.save(new PokerTableEntity("Test " + suffix, 6, 5, 10, 0, 100, 1000)).getId();
        service.open(tableId);
    }

    @AfterEach
    void cleanUp() {
        service.close(tableId);
        jdbc.sql("DELETE FROM table_commands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM hands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM chip_transactions WHERE user_id IN (:u)").param("u", List.of(alice, bob)).update();
        jdbc.sql("DELETE FROM poker_tables WHERE id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", List.of(alice, bob)).update();
    }

    private UUID createUser(String name, long chips) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(chips);
            return users.save(user).getId();
        });
    }

    /** Sets when the player was last seen, counted back from the app's clock (which doesn't tick in tests). */
    private void lastSeen(UUID user, java.time.Duration ago) {
        jdbc.sql("UPDATE users SET last_seen_at = :at WHERE id = :u")
                .param("at", java.sql.Timestamp.from(clock.instant().minus(ago))).param("u", user).update();
    }

    private long balance(UUID user) {
        return users.findById(user).orElseThrow().getChipBalance();
    }

    private long count(String sql) {
        return jdbc.sql(sql).param("t", tableId).query(Long.class).single();
    }

    private void startHand() {
        Deck deck = new Deck();
        List<Card> cards = new ArrayList<>();
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        service.actor(tableId).submit(new StartHand(cards)).join();
    }

    private UUID toAct() {
        TableView v = service.view(tableId, null);
        String id = v.seats().stream().filter(s -> s.seat() == v.toActSeat()).findFirst().orElseThrow().playerId();
        return UUID.fromString(id);
    }

    @Test
    void lockedPlayerIsFoldedThenStoodUpWithTheirStack() {
        service.sitDown(tableId, alice, 0, 500);
        service.sitDown(tableId, bob, 1, 500);
        startHand(); // alice has the button and the small blind, and acts first heads-up
        jdbc.sql("UPDATE users SET locked_at = now() WHERE id = :u").param("u", alice).update();

        // Her turn: she's sat out and folded for, and the hand ends; the next round stands her up.
        assertEquals(false, service.removeAfterHand(tableId, alice).join());
        assertEquals(1, count("SELECT count(*) FROM hands WHERE table_id = :t"));
        service.removeBarredPlayers();
        service.actor(tableId).call(ctx -> null).join();

        assertEquals(0, count("SELECT count(*) FROM table_seats WHERE table_id = :t AND user_id = '" + alice + "'"));
        assertEquals(9_995, balance(alice));
        assertEquals(1, count("SELECT count(*) FROM table_seats WHERE table_id = :t"));
        assertEquals(true, service.removeAfterHand(tableId, alice).join());
    }

    @Test
    void playerWhoClosedTheAppIsStoodUpWithTheirStack() {
        service.sitDown(tableId, alice, 0, 500);
        service.sitDown(tableId, bob, 1, 500);
        lastSeen(alice, java.time.Duration.ofMinutes(6));
        lastSeen(bob, java.time.Duration.ofMinutes(1));

        service.removeAwayPlayers();
        service.actor(tableId).call(ctx -> null).join();

        assertEquals(0, count("SELECT count(*) FROM table_seats WHERE table_id = :t AND user_id = '" + alice + "'"));
        assertEquals(10_000, balance(alice));
        assertEquals(1, count("SELECT count(*) FROM table_seats WHERE table_id = :t AND user_id = '" + bob + "'"));
    }

    @Test
    void playerWhoClosedTheAppMidHandIsFoldedForThenStoodUp() {
        service.sitDown(tableId, alice, 0, 500);
        service.sitDown(tableId, bob, 1, 500);
        startHand(); // alice has the button and acts first heads-up
        lastSeen(alice, java.time.Duration.ofMinutes(6));

        service.removeAwayPlayers(); // her turn: sat out and folded, which ends the hand
        service.actor(tableId).call(ctx -> null).join();
        assertEquals(1, count("SELECT count(*) FROM hands WHERE table_id = :t"));
        service.removeAwayPlayers();
        service.actor(tableId).call(ctx -> null).join();

        assertEquals(0, count("SELECT count(*) FROM table_seats WHERE table_id = :t AND user_id = '" + alice + "'"));
        assertEquals(9_995, balance(alice));
    }

    @Test
    void deletedAccountsStackIsForfeited() {
        service.sitDown(tableId, alice, 0, 500);
        service.sitDown(tableId, bob, 1, 500);
        jdbc.sql("UPDATE users SET deleted_at = now(), chip_balance = 0 WHERE id = :u").param("u", bob).update();

        assertEquals(true, service.removeAfterHand(tableId, bob).join());

        assertEquals(1, count("SELECT count(*) FROM table_seats WHERE table_id = :t"));
        assertEquals(0, balance(bob));
        assertEquals(0, count("SELECT count(*) FROM chip_transactions WHERE table_id = :t AND type = 'CASH_OUT'"));
    }

    @Test
    void buyInPlayAHandAndCashOut() {
        service.sitDown(tableId, alice, 0, 500);
        service.sitDown(tableId, bob, 1, 500);
        assertEquals(9_500, balance(alice));
        assertEquals(2, count("SELECT count(*) FROM table_seats WHERE table_id = :t"));
        assertEquals(2, count("SELECT count(*) FROM chip_transactions WHERE table_id = :t AND type = 'BUY_IN'"));

        startHand(); // alice has the button and acts first heads-up
        assertEquals(1, count("SELECT count(*) FROM table_commands WHERE table_id = :t"));
        assertThrows(IllegalActionException.class, () -> service.standUp(tableId, alice));
        service.act(tableId, alice, ActionType.RAISE, 30);
        assertEquals(2, count("SELECT count(*) FROM table_commands WHERE table_id = :t"));
        service.act(tableId, bob, ActionType.FOLD, 0);

        assertEquals(1, count("SELECT count(*) FROM hands WHERE table_id = :t"));
        assertEquals(2, count("SELECT count(*) FROM hand_players hp JOIN hands h ON h.id = hp.hand_id WHERE h.table_id = :t"));
        // Small blind, big blind, the raise, the fold, and the 20 nobody called going back.
        assertEquals(5, count("SELECT count(*) FROM hand_actions a JOIN hands h ON h.id = a.hand_id WHERE h.table_id = :t"));
        assertEquals(30, count("SELECT a.street_total FROM hand_actions a JOIN hands h ON h.id = a.hand_id"
                + " WHERE h.table_id = :t AND a.action_type = 'RAISE'"));
        assertEquals(20, count("SELECT a.amount FROM hand_actions a JOIN hands h ON h.id = a.hand_id"
                + " WHERE h.table_id = :t AND a.action_type = 'RETURNED'"));
        assertEquals(20, count("SELECT sum(p.amount) FROM pots p JOIN hands h ON h.id = p.hand_id WHERE h.table_id = :t"));
        assertEquals(0, count("SELECT count(*) FROM table_commands WHERE table_id = :t"), "log cleared with the hand");
        assertEquals(510, count("SELECT stack FROM table_seats WHERE table_id = :t AND seat_index = 0"));
        assertEquals(490, count("SELECT stack FROM table_seats WHERE table_id = :t AND seat_index = 1"));

        service.standUp(tableId, alice);
        assertEquals(10_010, balance(alice));
        assertEquals(1, count("SELECT count(*) FROM table_seats WHERE table_id = :t"));
        assertEquals(1, count("SELECT count(*) FROM chip_transactions WHERE table_id = :t AND type = 'CASH_OUT'"));
    }

    @Test
    void buyInNeedsEnoughChipsAndARealSeat() {
        UUID poor = createUser("poor" + UUID.randomUUID().toString().substring(0, 8), 50);
        try {
            assertThrows(IllegalActionException.class, () -> service.sitDown(tableId, poor, 0, 100));
            assertThrows(IllegalActionException.class, () -> service.sitDown(tableId, alice, 0, 50), "below min buy-in");
            assertThrows(IllegalActionException.class, () -> service.sitDown(tableId, alice, 9, 500), "no seat 9");
            assertEquals(0, count("SELECT count(*) FROM table_seats WHERE table_id = :t"));
            assertEquals(50, balance(poor));
        } finally {
            jdbc.sql("DELETE FROM users WHERE id = :u").param("u", poor).update();
        }
    }

    @Test
    void runningHandSurvivesClosingAndReopeningTheTable() {
        service.sitDown(tableId, alice, 0, 500);
        service.sitDown(tableId, bob, 1, 500);
        startHand();
        service.act(tableId, toAct(), ActionType.CALL, 0);
        TableView aliceBefore = service.view(tableId, alice);
        TableView bobBefore = service.view(tableId, bob);

        service.close(tableId); // as if the server went away
        service.open(tableId);

        assertEquals(aliceBefore, service.view(tableId, alice));
        assertEquals(bobBefore, service.view(tableId, bob));
        service.act(tableId, toAct(), ActionType.CHECK, 0); // the hand carries on: flop
        assertEquals(3, service.view(tableId, null).board().size());
        assertTrue(count("SELECT count(*) FROM table_commands WHERE table_id = :t") >= 3);
    }
}
