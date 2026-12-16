package com.poker.holdem.table.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.auth.TokenService;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
import com.poker.holdem.table.TableService;
import com.poker.holdem.table.TableTestAccess;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The table REST API and WebSocket against a running server and a real Postgres. Not
 * transactional: the table's thread commits its own rows, which are deleted afterwards. Hands
 * only start when the test starts them, with an unshuffled deck.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.action-timeout=1h"
})
class TableApiTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort int port;
    @Autowired MockMvc mvc;
    @Autowired TableService service;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired TokenService tokens;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;

    private long tableId;
    private UUID alice;
    private UUID bob;
    private String aliceToken;
    private String bobToken;
    private final List<WebSocketSession> sockets = new ArrayList<>();

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix);
        bob = createUser("bob" + suffix);
        aliceToken = tokens.issue(users.findById(alice).orElseThrow());
        bobToken = tokens.issue(users.findById(bob).orElseThrow());
        tableId = tables.save(new PokerTableEntity("Test " + suffix, 6, 5, 10, 0, 100, 1000)).getId();
        service.open(tableId);
    }

    @AfterEach
    void cleanUp() throws Exception {
        for (WebSocketSession s : sockets) {
            s.close();
        }
        service.close(tableId);
        jdbc.sql("DELETE FROM table_commands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM hands WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM chat_messages WHERE room = :t").param("t", Long.toString(tableId)).update();
        jdbc.sql("DELETE FROM chip_transactions WHERE user_id IN (:u)").param("u", List.of(alice, bob)).update();
        jdbc.sql("DELETE FROM poker_tables WHERE id = :t").param("t", tableId).update();
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", List.of(alice, bob)).update();
    }

    private UUID createUser(String name) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(10_000);
            return users.save(user).getId();
        });
    }

    private void sit(String token, int seat) throws Exception {
        mvc.perform(post("/api/tables/{id}/seats", tableId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seat\":" + seat + ",\"buyIn\":500}"))
                .andExpect(status().isOk());
    }

    private void startHand() {
        Deck deck = new Deck();
        List<Card> cards = new ArrayList<>();
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        TableTestAccess.actor(service, tableId).submit(new StartHand(cards)).join();
    }

    // ---------------------------------------------------------------------------------------
    // REST
    // ---------------------------------------------------------------------------------------

    @Test
    void lobbyListsRunningTablesIncludingTheStarterTables() throws Exception {
        String body = mvc.perform(get("/api/tables").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("Penny Lane", "Main Street", "High Rollers", "\"id\":" + tableId);
    }

    @Test
    void lobbyListsTheStakeLevelsWithTheirTables() throws Exception {
        String body = mvc.perform(get("/api/tables/levels").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode levels = JSON.readTree(body);
        assertThat(levels.findValuesAsString("id")).contains("micro", "low", "high");
        assertThat(levels.get(0).path("bigBlind").asLong()).isEqualTo(2);
        assertThat(levels.get(0).path("tables").get(0).path("name").asString()).isEqualTo("Penny Lane");
        assertThat(levels.get(0).path("tables").get(0).path("speed").asString()).isEqualTo("normal");
        assertThat(levels.get(0).path("tables").get(0).path("actionSeconds").asLong()).isEqualTo(3600); // app.tables here
    }

    @Test
    void lobbyListsTheClockSpeeds() throws Exception {
        String body = mvc.perform(get("/api/tables/speeds").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode speeds = JSON.readTree(body);
        assertThat(speeds.findValuesAsString("id")).containsExactly("normal", "turbo");
        assertThat(speeds.get(0).path("actionSeconds").asLong()).isEqualTo(3600); // normal uses app.tables
        assertThat(speeds.get(0).path("timeBankSeconds").asLong()).isEqualTo(45);
        assertThat(speeds.get(1).path("name").asString()).isEqualTo("Turbo");
        assertThat(speeds.get(1).path("actionSeconds").asLong()).isEqualTo(15);
        assertThat(speeds.get(1).path("timeBankSeconds").asLong()).isEqualTo(20);
    }

    @Test
    void playAtAnUnknownSpeedIsNotFound() throws Exception {
        mvc.perform(post("/api/tables/levels/micro/play").param("speed", "glacial")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void playAtAnUnknownLevelIsNotFound() throws Exception {
        mvc.perform(post("/api/tables/levels/nope/play").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void tablesNeedALogin() throws Exception {
        mvc.perform(get("/api/tables")).andExpect(status().isUnauthorized());
    }

    @Test
    void sitDownShowsYourSeatAndTakesTheBuyIn() throws Exception {
        mvc.perform(post("/api/tables/{id}/seats", tableId).header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seat\":2,\"buyIn\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yourSeat").value(2))
                .andExpect(jsonPath("$.street").value("WAITING"))
                .andExpect(jsonPath("$.seats[0].stack").value(500))
                .andExpect(jsonPath("$.seats[0].avatar").isNotEmpty());
        assertThat(users.findById(alice).orElseThrow().getChipBalance()).isEqualTo(9_500);

        mvc.perform(post("/api/tables/{id}/seats", tableId).header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seat\":2,\"buyIn\":500}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Seat 2 is taken"));
        mvc.perform(post("/api/tables/{id}/seats", tableId).header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seat\":-1,\"buyIn\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.seat").exists());
        mvc.perform(post("/api/tables/{id}/seats", tableId).header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seat\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.buyIn").exists());
        mvc.perform(get("/api/tables/{id}", 999_999_999).header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/tables/{id}/seats/me", tableId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yourSeat").value(-1));
        assertThat(users.findById(alice).orElseThrow().getChipBalance()).isEqualTo(10_000);
    }

    @Test
    void eachPlayerSeesOnlyTheirOwnCardsAndActsInTurn() throws Exception {
        sit(aliceToken, 0);
        sit(bobToken, 1);
        startHand(); // alice has the button and acts first heads-up

        mvc.perform(get("/api/tables/{id}", tableId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.street").value("PRE_FLOP"))
                .andExpect(jsonPath("$.seats[0].holeCards.length()").value(2))
                .andExpect(jsonPath("$.seats[1].holeCards.length()").value(0))
                .andExpect(jsonPath("$.legalActions.yourTurn").value(true))
                .andExpect(jsonPath("$.legalActions.callAmount").value(5))
                .andExpect(jsonPath("$.legalActions.minRaiseTo").value(20))
                .andExpect(jsonPath("$.actionClock.seat").value(0))
                .andExpect(jsonPath("$.actionClock.timeBankMsLeft").value(45_000));
        mvc.perform(get("/api/tables/{id}", tableId).header("Authorization", "Bearer " + bobToken))
                .andExpect(jsonPath("$.seats[0].holeCards.length()").value(0))
                .andExpect(jsonPath("$.seats[1].holeCards.length()").value(2))
                .andExpect(jsonPath("$.legalActions.yourTurn").value(false));

        mvc.perform(post("/api/tables/{id}/actions", tableId).header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"CHECK\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("It's not your turn"));
        mvc.perform(post("/api/tables/{id}/actions", tableId).header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"RAISE\",\"amount\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentBet").value(30))
                .andExpect(jsonPath("$.toActSeat").value(1));
    }

    private void act(String token, String type) throws Exception {
        mvc.perform(post("/api/tables/{id}/actions", tableId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"" + type + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void loserMucksAtShowdownAndMayShowAfterTheHand() throws Exception {
        sit(aliceToken, 0);
        sit(bobToken, 1);
        // Heads-up, alice has the button: bob is dealt first. Bob gets aces, alice 7-2.
        List<Card> top = Card.fromCodes("Ah2cAd7d3sKsQs9h4s8c5sJd");
        List<Card> cards = new ArrayList<>(top);
        Deck deck = new Deck();
        while (deck.remaining() > 0) {
            Card c = deck.deal();
            if (!top.contains(c)) {
                cards.add(c);
            }
        }
        TableTestAccess.actor(service, tableId).submit(new StartHand(cards)).join();
        act(aliceToken, "CALL");
        act(bobToken, "CHECK");
        for (int street = 0; street < 3; street++) {
            act(bobToken, "CHECK");
            act(aliceToken, "CHECK");
        }

        mvc.perform(get("/api/tables/{id}", tableId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.street").value("WAITING"))
                .andExpect(jsonPath("$.canShowCards").value(true));
        mvc.perform(get("/api/tables/{id}", tableId).header("Authorization", "Bearer " + bobToken))
                .andExpect(jsonPath("$.canShowCards").value(false));
        String saved = "SELECT final_status || ' ' || hand_rank || ' ' || cards_shown FROM hand_players p "
                + "JOIN hands h ON h.id = p.hand_id WHERE h.table_id = :t AND p.user_id = :u";
        assertEquals("MUCKED HIGH_CARD false",
                jdbc.sql(saved).param("t", tableId).param("u", alice).query(String.class).single());
        assertEquals("SHOWDOWN ONE_PAIR true",
                jdbc.sql(saved).param("t", tableId).param("u", bob).query(String.class).single());

        mvc.perform(post("/api/tables/{id}/show-cards", tableId).header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/tables/{id}/show-cards", tableId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canShowCards").value(false));
        assertEquals("MUCKED HIGH_CARD true",
                jdbc.sql(saved).param("t", tableId).param("u", alice).query(String.class).single());
    }

    // ---------------------------------------------------------------------------------------
    // WebSocket
    // ---------------------------------------------------------------------------------------

    private String ticket(String token) throws Exception {
        String body = mvc.perform(post("/api/tables/socket-ticket").header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).path("ticket").asString();
    }

    private record Socket(WebSocketSession session, BlockingQueue<JsonNode> inbox) {
        void send(String json) throws Exception {
            session.sendMessage(new TextMessage(json));
        }

        /** The next message of this type, skipping others; fails after 5 s. */
        JsonNode next(String type) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (true) {
                JsonNode m = inbox.poll(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (m == null) {
                    throw new AssertionError("No '" + type + "' message within 5 s");
                }
                if (m.path("type").asString().equals(type)) {
                    return m;
                }
            }
        }
    }

    private Socket connect(String ticket) throws Exception {
        BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
        WebSocketSession session = new StandardWebSocketClient().execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession s, TextMessage message) {
                inbox.add(JSON.readTree(message.getPayload()));
            }
        }, null, URI.create("ws://localhost:" + port + "/ws?ticket=" + ticket)).get(5, TimeUnit.SECONDS);
        sockets.add(session);
        return new Socket(session, inbox);
    }

    @Test
    void socketNeedsAValidOneTimeTicket() throws Exception {
        String ticket = ticket(aliceToken);
        connect(ticket);
        try {
            connect(ticket);
            throw new AssertionError("A ticket must only work once");
        } catch (java.util.concurrent.ExecutionException expected) {
            // handshake refused
        }
    }

    @Test
    void socketStreamsEachPlayersViewAndTakesActions() throws Exception {
        sit(aliceToken, 0);
        sit(bobToken, 1);
        Socket a = connect(ticket(aliceToken));
        Socket b = connect(ticket(bobToken));
        a.send("{\"type\":\"subscribe\",\"tableId\":" + tableId + "}");
        b.send("{\"type\":\"subscribe\",\"tableId\":" + tableId + "}");
        assertThat(a.next("state").path("state").path("yourSeat").asInt()).isEqualTo(0);
        assertThat(b.next("state").path("state").path("yourSeat").asInt()).isEqualTo(1);

        startHand();
        JsonNode aliceStart = a.next("state");
        JsonNode bobStart = b.next("state");
        assertThat(aliceStart.path("state").path("seats").get(0).path("holeCards").size()).isEqualTo(2);
        assertThat(bobStart.path("state").path("seats").get(0).path("holeCards").size()).isZero();
        List<Integer> aliceDealt = new ArrayList<>();
        aliceStart.path("events").forEach(e -> {
            if (e.path("type").asString().equals(TableEvent.HoleCardsDealt.class.getSimpleName())) {
                aliceDealt.add(e.path("seat").asInt());
            }
        });
        assertThat(aliceDealt).containsExactly(0); // only her own deal

        a.send("{\"type\":\"act\",\"tableId\":" + tableId + ",\"commandId\":\"c1\",\"action\":\"CALL\"}");
        JsonNode afterCall = b.next("state");
        assertThat(afterCall.path("events").get(0).path("action").asString()).isEqualTo("CALL");
        assertThat(afterCall.path("state").path("legalActions").path("yourTurn").asBoolean()).isTrue();

        a.send("{\"type\":\"act\",\"tableId\":" + tableId + ",\"commandId\":\"c1\",\"action\":\"CALL\"}");
        b.send("{\"type\":\"act\",\"tableId\":" + tableId + ",\"commandId\":\"c2\",\"action\":\"RAISE\",\"amount\":15}");
        JsonNode error = b.next("error");
        assertThat(error.path("commandId").asString()).isEqualTo("c2");
        assertThat(error.path("message").asString()).startsWith("Raise to between");

        TableView view = service.view(tableId, null);
        assertThat(view.currentBet()).isEqualTo(10); // the repeated c1 was ignored
        assertThat(view.toActSeat()).isEqualTo(1);
    }

    @Test
    void seatedPlayersChatAndWatchersRead() throws Exception {
        sit(aliceToken, 0);
        Socket a = connect(ticket(aliceToken));
        Socket b = connect(ticket(bobToken)); // bob only watches
        a.send("{\"type\":\"subscribe\",\"tableId\":" + tableId + "}");
        JsonNode history = a.next("chatHistory");
        assertThat(history.path("maxLength").asInt()).isPositive();
        assertThat(history.path("messages").size()).isZero();

        a.send("{\"type\":\"chat\",\"tableId\":" + tableId + ",\"commandId\":\"m1\",\"text\":\"evening all\"}");
        JsonNode mine = a.next("chat");
        assertThat(mine.path("tableId").asLong()).isEqualTo(tableId);
        assertThat(mine.path("message").path("text").asString()).isEqualTo("evening all");
        assertThat(mine.path("message").path("username").asString()).startsWith("alice");

        b.send("{\"type\":\"subscribe\",\"tableId\":" + tableId + "}");
        JsonNode bobHistory = b.next("chatHistory");
        assertThat(bobHistory.path("messages").get(0).path("text").asString()).isEqualTo("evening all");

        b.send("{\"type\":\"chat\",\"tableId\":" + tableId + ",\"commandId\":\"m2\",\"text\":\"hi\"}");
        JsonNode refused = b.next("error");
        assertThat(refused.path("commandId").asString()).isEqualTo("m2");
        assertThat(refused.path("message").asString()).isEqualTo("Take a seat to chat");

        a.send("{\"type\":\"chat\",\"tableId\":" + tableId + ",\"commandId\":\"m1\",\"text\":\"evening all\"}");
        a.send("{\"type\":\"chat\",\"tableId\":" + tableId + ",\"commandId\":\"m3\",\"text\":\"good luck\"}");
        assertThat(b.next("chat").path("message").path("text").asString()).isEqualTo("good luck"); // m1 sent once
        assertThat(jdbc.sql("SELECT count(*) FROM chat_messages WHERE room = :t").param("t", Long.toString(tableId))
                .query(Integer.class).single()).isEqualTo(2);
    }
}
