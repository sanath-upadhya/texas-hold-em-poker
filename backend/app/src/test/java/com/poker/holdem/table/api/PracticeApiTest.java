package com.poker.holdem.table.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.auth.TokenService;
import com.poker.holdem.coach.PracticeHandHistory;
import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.MutableClock;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.TableActor;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.PracticeHandLog;
import com.poker.holdem.table.practice.PracticeTables;
import com.poker.holdem.table.practice.PracticeTestAccess;
import com.poker.holdem.user.UserService;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Practice tables through the API, against a real Postgres. Hands only start when the test
 * starts them; bots think for a few milliseconds.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.bot-think-time=5ms"
})
class PracticeApiTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String THREE_BOTS = """
            {"levelId":"low","bots":[{"difficulty":"EASY","style":50},{"difficulty":"MEDIUM","style":10},
             {"difficulty":"HARD","style":90}]}""";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;
    @Autowired PracticeTables practice;
    @Autowired PracticeHandLog handLog;
    @Autowired PracticeHandHistory handHistory;
    @Autowired UserService userService;
    @Autowired MutableClock clock;

    private UUID alice;
    private String aliceToken;
    private String bobToken;
    private UUID bob;

    @BeforeEach
    void setUp() {
        clock.reset();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix);
        bob = createUser("bob" + suffix);
        aliceToken = tokens.issue(users.findById(alice).orElseThrow());
        bobToken = tokens.issue(users.findById(bob).orElseThrow());
    }

    @AfterEach
    void cleanUp() {
        for (UUID user : List.of(alice, bob)) {
            jdbc.sql("SELECT id FROM practice_tables WHERE user_id = :u").param("u", user).query(Long.class)
                    .optional().ifPresent(id -> practice.end(-id));
        }
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", List.of(alice, bob)).update();
    }

    private UUID createUser(String name) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.CROWN);
            user.credit(10_000);
            return users.save(user).getId();
        });
    }

    private ResultActions start(String token, String body) throws Exception {
        return mvc.perform(post("/api/practice").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long startThreeBots() throws Exception {
        String body = start(aliceToken, THREE_BOTS).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).path("tableId").asLong();
    }

    private JsonNode table(String token, long tableId) throws Exception {
        return JSON.readTree(mvc.perform(get("/api/tables/{id}", tableId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void optionsListTheBlindsSpeedsAndDifficulties() throws Exception {
        mvc.perform(get("/api/practice/options").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxBots").value(8))
                .andExpect(jsonPath("$.startingBigBlinds").value(100))
                .andExpect(jsonPath("$.difficulties[0].id").value("EASY"))
                .andExpect(jsonPath("$.difficulties[0].available").value(true))
                .andExpect(jsonPath("$.difficulties[2].id").value("HARD"))
                .andExpect(jsonPath("$.difficulties[2].available").value(true))
                .andExpect(jsonPath("$.blinds[1].levelId").value("low"))
                .andExpect(jsonPath("$.blinds[1].bigBlind").value(10))
                .andExpect(jsonPath("$.speeds[0].id").value("normal"))
                .andExpect(jsonPath("$.speeds[2].id").value("relaxed"))
                .andExpect(jsonPath("$.speeds[2].actionSeconds").value(0));
    }

    @Test
    void startSeatsYouWithTheBotsOnPracticeChips() throws Exception {
        long tableId = startThreeBots();
        assertThat(tableId).isNegative();

        JsonNode state = table(aliceToken, tableId);
        assertThat(state.path("practice").asBoolean()).isTrue();
        assertThat(state.path("name").asString()).isEqualTo("Practice · 3 bots");
        assertThat(state.path("maxSeats").asInt()).isEqualTo(4);
        assertThat(state.path("bigBlind").asLong()).isEqualTo(10);
        assertThat(state.path("yourSeat").asInt()).isZero();
        assertThat(state.path("seats")).hasSize(4);
        for (JsonNode seat : state.path("seats")) {
            assertThat(seat.path("stack").asLong()).isEqualTo(1_000);
        }
        assertThat(state.path("seats").get(0).path("avatar").asString()).isEqualTo("CROWN");
        assertThat(state.path("seats").get(1).path("playerId").asString()).startsWith("bot-");
        assertThat(state.path("seats").get(1).path("name").asString()).isEqualTo("Ace");

        assertThat(users.findById(alice).orElseThrow().getChipBalance())
                .as("the real balance is untouched").isEqualTo(10_000);
        mvc.perform(get("/api/practice").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tableId").value(tableId));
    }

    @Test
    void aPracticeTableIsOnlyForItsPlayer() throws Exception {
        long tableId = startThreeBots();
        mvc.perform(get("/api/tables/{id}", tableId).header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/tables/{id}/sit-out", tableId).header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/practice").header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void relaxedTablesHaveNoClock() throws Exception {
        String body = start(aliceToken, """
                {"levelId":"micro","speed":"relaxed","bots":[{"difficulty":"EASY","style":50}]}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode state = table(aliceToken, JSON.readTree(body).path("tableId").asLong());
        assertThat(state.path("speedName").asString()).isEqualTo("Relaxed");
        assertThat(state.path("actionSeconds").asLong()).isZero();
        assertThat(state.path("seats").get(0).path("stack").asLong()).isEqualTo(200);
    }

    @Test
    void choicesThatAreNotOfferedAreRefused() throws Exception {
        start(aliceToken, """
                {"levelId":"low","bots":[{"difficulty":"EXPERT","style":50}]}""").andExpect(status().isBadRequest());
        start(aliceToken, """
                {"levelId":"low","bots":[{"difficulty":"EASY","style":101}]}""").andExpect(status().isBadRequest());
        start(aliceToken, """
                {"levelId":"nope","bots":[{"difficulty":"EASY","style":50}]}""").andExpect(status().isBadRequest());
        start(aliceToken, """
                {"levelId":"low","speed":"glacial","bots":[{"difficulty":"EASY","style":50}]}""")
                .andExpect(status().isBadRequest());
        start(aliceToken, """
                {"levelId":"low","bots":[]}""").andExpect(status().isBadRequest());
        String nine = String.join(",", Collections.nCopies(9, "{\"difficulty\":\"EASY\",\"style\":50}"));
        start(aliceToken, "{\"levelId\":\"low\",\"bots\":[" + nine + "]}").andExpect(status().isBadRequest());
    }

    @Test
    void startingAgainReplacesTheOldTable() throws Exception {
        long first = startThreeBots();
        long second = startThreeBots();
        assertThat(second).isNotEqualTo(first);
        assertThat(practice.runs(first)).isFalse();
        mvc.perform(get("/api/tables/{id}", first).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
        table(aliceToken, second);
    }

    @Test
    void endingClosesTheTable() throws Exception {
        long tableId = startThreeBots();
        mvc.perform(delete("/api/practice").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNoContent());
        assertThat(practice.runs(tableId)).isFalse();
        mvc.perform(get("/api/practice").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/practice").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void anIdleTableClosesItself() throws Exception {
        long tableId = startThreeBots();
        clock.advance(Duration.ofMinutes(9));
        table(aliceToken, tableId); // activity keeps it open
        clock.advance(Duration.ofMinutes(9));
        practice.sweep();
        assertThat(practice.runs(tableId)).isTrue();

        clock.advance(Duration.ofMinutes(2));
        practice.sweep();
        assertThat(practice.runs(tableId)).isFalse();
        mvc.perform(get("/api/practice").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void rebuyRefillsAShortStackBetweenHands() throws Exception {
        long tableId = startThreeBots();
        mvc.perform(post("/api/practice/rebuy").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isConflict());

        TableActor actor = PracticeTestAccess.actor(practice, tableId);
        String me = alice.toString();
        actor.call(ctx -> {
            ctx.apply(new Command.StandUp(me));
            return ctx.apply(new Command.SitDown(me, "alice", 0, 30));
        }).join();
        mvc.perform(post("/api/practice/rebuy").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats[0].stack").value(1_000))
                .andExpect(jsonPath("$.yourSeat").value(0));
        assertThat(users.findById(alice).orElseThrow().getChipBalance()).isEqualTo(10_000);
    }

    /** Waits (up to 5 s) until it's alice's turn, or the hand is over; true if it's her turn. */
    private boolean waitForAlice(TableActor actor) throws InterruptedException {
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < until) {
            if (actor.view(alice.toString()).join().legalActions().isPresent()) {
                return true;
            }
            if (actor.view(null).join().street() == null) {
                return false;
            }
            Thread.sleep(5);
        }
        return false;
    }

    private ResultActions coach(boolean on) throws Exception {
        return mvc.perform(put("/api/practice/coach").header("Authorization", "Bearer " + aliceToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"on\":" + on + "}"));
    }

    @Test
    void theCoachHintsOnYourTurnAndGradesYourMove() throws Exception {
        String body = start(aliceToken, """
                {"levelId":"low","speed":"relaxed","bots":[{"difficulty":"HARD","style":50}]}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tableId = JSON.readTree(body).path("tableId").asLong();
        TableActor actor = PracticeTestAccess.actor(practice, tableId);
        assertThat(table(aliceToken, tableId).path("coach").path("on").asBoolean()).isTrue();

        actor.submit(new Command.StartHand(unshuffledDeck())).join();
        assertThat(waitForAlice(actor)).isTrue();
        JsonNode coach = table(aliceToken, tableId).path("coach");
        JsonNode hint = coach.path("hint");
        assertThat(hint.isObject()).as(coach.toString()).isTrue();
        assertThat(hint.path("street").asString()).isEqualTo("PRE_FLOP");
        assertThat(hint.path("winPercent").asInt()).isBetween(0, 100);
        assertThat(hint.path("move").asString()).isIn("FOLD", "CHECK", "CALL", "RAISE", "ALL_IN");
        assertThat(hint.path("made").asString()).isEqualTo("PREFLOP");
        assertThat(coach.path("note").isNull()).isTrue();

        // Off: no hint, saved for next time; on again on her turn: a hint at once. Each change is
        // sent to her open table too.
        List<TableActor.Update> sent = new java.util.concurrent.CopyOnWriteArrayList<>();
        actor.subscribe(sent::add);
        coach(false).andExpect(status().isOk())
                .andExpect(jsonPath("$.on").value(false))
                .andExpect(jsonPath("$.table.coach.on").value(false))
                .andExpect(jsonPath("$.table.coach.hint").doesNotExist());
        assertThat(users.findById(alice).orElseThrow().isCoachHints()).isFalse();
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.coachHints").value(false));
        coach(true).andExpect(status().isOk())
                .andExpect(jsonPath("$.table.coach.on").value(true))
                .andExpect(jsonPath("$.table.coach.hint.move").exists());
        assertThat(sent).hasSize(2).allSatisfy(u -> assertThat(u.events()).isEmpty());

        TableView view = actor.view(alice.toString()).join();
        ActionType move = view.legalActions().orElseThrow().canCheck() ? ActionType.CHECK : ActionType.CALL;
        actor.submit(new Command.Act(alice.toString(), move, 0)).join();
        JsonNode note = table(aliceToken, tableId).path("coach").path("note");
        assertThat(note.isObject()).isTrue();
        assertThat(note.path("played").asString()).isEqualTo(move.name());
        assertThat(note.path("verdict").asString()).isIn("GOOD", "COULD_BE_BETTER", "COSTLY");
    }

    @Test
    void theCoachSwitchIsSavedWithoutAPracticeTable() throws Exception {
        coach(false).andExpect(status().isOk())
                .andExpect(jsonPath("$.on").value(false))
                .andExpect(jsonPath("$.table").doesNotExist());
        long tableId = startThreeBots();
        assertThat(table(aliceToken, tableId).path("coach").path("on").asBoolean()).isFalse();
        assertThat(table(aliceToken, tableId).path("coach").path("hint").isNull()).isTrue();
    }

    @Test
    void aBotThatGoesBrokeIsReplacedAfterTheHand() throws Exception {
        String body = start(aliceToken, """
                {"levelId":"low","bots":[{"difficulty":"EASY","style":50}]}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tableId = JSON.readTree(body).path("tableId").asLong();
        TableActor actor = PracticeTestAccess.actor(practice, tableId);
        String me = alice.toString();
        // The bot has just enough for a blind and shoves every hand; alice calls until it's broke.
        BotPolicy shove = (view, legal, random) -> new BotPolicy.Move(ActionType.ALL_IN, 0);
        actor.call(ctx -> {
            actor.removeBot(ctx, "bot-0");
            return actor.seatBot(ctx, "bot-0", "Ace", 1, 10, shove);
        }).join();

        for (int hand = 0; hand < 40 && seat(actor, 1).playerId().equals("bot-0"); hand++) {
            List<Card> deck = unshuffledDeck();
            Collections.rotate(deck, hand * 7);
            actor.submit(new Command.StartHand(deck)).join();
            long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (actor.view(null).join().street() != null && System.nanoTime() < until) {
                TableView view = actor.view(me).join();
                if (view.legalActions().isPresent()) {
                    actor.submit(new Command.Act(me, view.legalActions().get().canCheck()
                            ? ActionType.CHECK : ActionType.CALL, 0)).join();
                }
                Thread.sleep(5);
            }
            Thread.sleep(50); // the after-hand work is queued behind the hand's last update
            if (seat(actor, 0).stack() == 0) {
                actor.call(ctx -> {
                    ctx.apply(new Command.StandUp(me));
                    return ctx.apply(new Command.SitDown(me, "alice", 0, 1_000));
                }).join();
            }
        }
        TableView.SeatView replacement = seat(actor, 1);
        assertThat(replacement.playerId()).isNotEqualTo("bot-0").startsWith("bot-");
        assertThat(replacement.name()).isNotEqualTo("Ace");
        assertThat(replacement.stack()).isEqualTo(1_000);
    }

    @Test
    void finishedHandsAreSavedForTheBotsWithoutWhoThePersonWas() throws Exception {
        String body = start(aliceToken, """
                {"levelId":"low","bots":[{"difficulty":"HARD","style":70}]}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tableId = JSON.readTree(body).path("tableId").asLong();
        handLog.flush();
        long before = jdbc.sql("SELECT COALESCE(MAX(id), 0) FROM bot_hands").query(Long.class).single();

        playOneHandFolding(tableId);
        assertThat(handLog.flush()).isGreaterThanOrEqualTo(1);
        String me = alice.toString();

        List<String> rows = jdbc.sql("SELECT hand::text FROM bot_hands WHERE id > :before ORDER BY id")
                .param("before", before).query(String.class).list();
        try {
            String json = rows.stream().filter(r -> r.contains("\"HARD\"")).findFirst().orElseThrow();
            assertThat(json).doesNotContain(me).doesNotContain("alice");
            PracticeHandLog.StoredHand hand = PracticeHandLog.parse(json);
            assertThat(hand.bigBlind()).isEqualTo(10);
            assertThat(hand.seats()).hasSize(2);
            PracticeHandLog.StoredSeat person = hand.seats().stream().filter(PracticeHandLog.StoredSeat::human)
                    .findFirst().orElseThrow();
            PracticeHandLog.StoredSeat bot = hand.seats().stream().filter(s -> !s.human()).findFirst().orElseThrow();
            assertThat(person.difficulty()).isNull();
            assertThat(person.cards()).hasSize(2);
            assertThat(bot.difficulty()).isEqualTo(BotDifficulty.HARD);
            assertThat(bot.style()).isEqualTo(70);
            assertThat(bot.brain()).isEqualTo(BotBrain.RULES);
            assertThat(bot.paramsVersion()).isZero();
            assertThat(person.net() + bot.net()).isZero();
            assertThat(hand.actions()).isNotEmpty();
        } finally {
            jdbc.sql("DELETE FROM bot_hands WHERE id > :before").param("before", before).update();
        }
    }

    @Test
    void finishedHandsAreKeptForThePlayerToo() throws Exception {
        String body = start(aliceToken, """
                {"levelId":"low","bots":[{"difficulty":"MEDIUM","style":30}]}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tableId = JSON.readTree(body).path("tableId").asLong();
        handHistory.flush();

        playOneHandFolding(tableId);
        assertThat(handHistory.flush()).isGreaterThanOrEqualTo(1);

        var row = jdbc.sql("""
                SELECT big_blind, net_result, hand::text AS hand FROM practice_hand_history
                WHERE user_id = :u ORDER BY id DESC LIMIT 1""")
                .param("u", alice).query((rs, n) -> new Object[] {rs.getLong(1), rs.getLong(2), rs.getString(3)})
                .single();
        assertThat(row[0]).isEqualTo(10L);
        PracticeHandLog.StoredHand hand = PracticeHandLog.parse((String) row[2]);
        PracticeHandLog.StoredSeat person = hand.seats().stream().filter(PracticeHandLog.StoredSeat::human)
                .findFirst().orElseThrow();
        assertThat(row[1]).isEqualTo(person.net());
        assertThat(person.cards()).hasSize(2);
        assertThat(hand.seats()).filteredOn(st -> !st.human()).singleElement()
                .satisfies(bot -> assertThat(bot.difficulty()).isEqualTo(BotDifficulty.MEDIUM));
        // Only the player's own: bob has none.
        assertThat(jdbc.sql("SELECT COUNT(*) FROM practice_hand_history WHERE user_id = :u").param("u", bob)
                .query(Long.class).single()).isZero();
    }

    @Test
    void aPlayersOldPracticeHandsAreDeleted() {
        long old = insertPracticeHand(alice, clock.instant().minus(Duration.ofDays(91)));
        long recent = insertPracticeHand(alice, clock.instant().minus(Duration.ofDays(89)));
        handHistory.purge();
        assertThat(jdbc.sql("SELECT id FROM practice_hand_history WHERE id IN (:ids)")
                .param("ids", List.of(old, recent)).query(Long.class).list()).containsExactly(recent);
    }

    @Test
    void deletingTheAccountDeletesItsPracticeHands() {
        insertPracticeHand(alice, clock.instant());
        insertPracticeHand(bob, clock.instant());
        tx.executeWithoutResult(s -> userService.erase(users.findById(alice).orElseThrow()));
        assertThat(jdbc.sql("SELECT COUNT(*) FROM practice_hand_history WHERE user_id = :u").param("u", alice)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM practice_hand_history WHERE user_id = :u").param("u", bob)
                .query(Long.class).single()).isEqualTo(1);
    }

    private long insertPracticeHand(UUID user, java.time.Instant at) {
        return jdbc.sql("""
                INSERT INTO practice_hand_history (user_id, played_at, big_blind, net_result, hand)
                VALUES (:u, :at, 10, 0, '{}'::jsonb) RETURNING id""")
                .param("u", user).param("at", Timestamp.from(at)).query(Long.class).single();
    }

    /** Deals one hand at the practice table, alice folding whenever it's her turn. */
    private void playOneHandFolding(long tableId) throws Exception {
        TableActor actor = PracticeTestAccess.actor(practice, tableId);
        actor.submit(new Command.StartHand(unshuffledDeck())).join();
        String me = alice.toString();
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (actor.view(null).join().street() != null && System.nanoTime() < until) {
            TableView view = actor.view(me).join();
            if (view.legalActions().isPresent()) {
                actor.submit(new Command.Act(me, ActionType.FOLD, 0)).join();
            }
            Thread.sleep(5);
        }
    }

    @Test
    void oldPracticeHandsAreDeleted() {
        long id = jdbc.sql("""
                INSERT INTO bot_hands (played_at, big_blind, players, human_net, hand)
                VALUES (:at, 10, 2, 0, '{}'::jsonb) RETURNING id""")
                .param("at", Timestamp.from(clock.instant().minus(Duration.ofDays(91))))
                .query(Long.class).single();
        handLog.purge();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM bot_hands WHERE id = :id").param("id", id).query(Long.class)
                .single()).isZero();
    }

    private static List<Card> unshuffledDeck() {
        Deck deck = new Deck();
        List<Card> cards = new ArrayList<>();
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        return cards;
    }

    private static TableView.SeatView seat(TableActor actor, int seat) {
        return actor.view(null).join().seats().stream().filter(s -> s.seat() == seat).findFirst().orElseThrow();
    }
}
