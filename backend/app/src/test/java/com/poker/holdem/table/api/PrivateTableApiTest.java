package com.poker.holdem.table.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.auth.TokenService;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
import com.poker.holdem.table.TableService;
import com.poker.holdem.table.TableTestAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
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
 * Private tables against a real Postgres: creating, inviting, who can see and play, renewing the
 * link and closing. Not transactional: the table's thread commits its own rows, which are deleted
 * afterwards. Hands only start when the test starts them.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.action-timeout=1h"
})
class PrivateTableApiTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired TableService service;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;

    private UUID alice;
    private UUID bob;
    private UUID carol;
    private String aliceToken;
    private String bobToken;
    private String carolToken;
    private final List<Long> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix);
        bob = createUser("bob" + suffix);
        carol = createUser("carol" + suffix);
        aliceToken = tokens.issue(users.findById(alice).orElseThrow());
        bobToken = tokens.issue(users.findById(bob).orElseThrow());
        carolToken = tokens.issue(users.findById(carol).orElseThrow());
    }

    @AfterEach
    void cleanUp() {
        List<UUID> people = List.of(alice, bob, carol);
        created.addAll(jdbc.sql("SELECT id FROM poker_tables WHERE host_user_id IN (:u)").param("u", people)
                .query(Long.class).list());
        for (long id : created) {
            service.close(id);
            jdbc.sql("DELETE FROM table_commands WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM hands WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM table_leases WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM chip_transactions WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM poker_tables WHERE id = :t").param("t", id).update();
        }
        jdbc.sql("DELETE FROM chip_transactions WHERE user_id IN (:u)").param("u", people).update();
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", people).update();
    }

    private UUID createUser(String name) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.values()[0]);
            user.credit(10_000);
            return users.save(user).getId();
        });
    }

    private ResultActions create(String token, String body) throws Exception {
        return mvc.perform(post("/api/private-tables").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Alice opens a 6-seat table at the low blinds; returns its id and invite code. */
    private JsonNode aliceOpensATable() throws Exception {
        String body = create(aliceToken, "{\"name\":\" Friday night \",\"levelId\":\"low\",\"seats\":6}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode table = JSON.readTree(body);
        created.add(table.path("id").asLong());
        return table;
    }

    private ResultActions getAs(String token, String url, Object... vars) throws Exception {
        return mvc.perform(get(url, vars).header("Authorization", "Bearer " + token));
    }

    private ResultActions postAs(String token, String url, Object... vars) throws Exception {
        return mvc.perform(post(url, vars).header("Authorization", "Bearer " + token));
    }

    private ResultActions sit(String token, long tableId, int seat) throws Exception {
        return mvc.perform(post("/api/tables/{id}/seats", tableId).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"seat\":" + seat + ",\"buyIn\":500}"));
    }

    private long balance(UUID user) {
        return users.findById(user).orElseThrow().getChipBalance();
    }

    @Test
    void optionsOfferTheStakeLevelsAndARelaxedClock() throws Exception {
        String body = getAs(aliceToken, "/api/private-tables/options")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minSeats").value(2))
                .andExpect(jsonPath("$.maxSeats").value(9))
                .andExpect(jsonPath("$.blinds[1].levelId").value("low"))
                .andExpect(jsonPath("$.blinds[1].minBuyIn").value(200))
                .andReturn().getResponse().getContentAsString();
        assertThat(JSON.readTree(body).path("speeds").findValuesAsString("id"))
                .containsExactly("normal", "turbo", "relaxed");
    }

    @Test
    void theHostOpensATableAndSeesItInTheirLists() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        assertThat(table.path("name").asString()).isEqualTo("Friday night");
        assertThat(table.path("host").asBoolean()).isTrue();
        assertThat(table.path("inviteCode").asString()).matches("[A-HJ-NP-Z2-9]{6}");
        assertThat(table.path("maxSeats").asInt()).isEqualTo(6);
        assertThat(table.path("bigBlind").asLong()).isEqualTo(10);
        assertThat(table.path("speedName").asString()).isEqualTo("Normal");

        getAs(aliceToken, "/api/private-tables")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id));
        String lobby = getAs(aliceToken, "/api/tables").andReturn().getResponse().getContentAsString();
        assertThat(lobby).contains("\"id\":" + id);
        getAs(aliceToken, "/api/tables/{id}", id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privateTable").value(true))
                .andExpect(jsonPath("$.name").value("Friday night"));
    }

    @Test
    void otherPlayersCantSeeOrJoinWithoutTheInvite() throws Exception {
        long id = aliceOpensATable().path("id").asLong();

        String lobby = getAs(bobToken, "/api/tables").andReturn().getResponse().getContentAsString();
        assertThat(lobby).doesNotContain("\"id\":" + id + ",");
        String levels = getAs(bobToken, "/api/tables/levels").andReturn().getResponse().getContentAsString();
        assertThat(levels).doesNotContain("Friday night");
        getAs(bobToken, "/api/private-tables").andExpect(jsonPath("$.length()").value(0));
        getAs(bobToken, "/api/private-tables/{id}", id).andExpect(status().isNotFound());
        getAs(bobToken, "/api/tables/{id}", id).andExpect(status().isNotFound());
        sit(bobToken, id, 1).andExpect(status().isNotFound());
        assertThat(balance(bob)).isEqualTo(10_000);
    }

    @Test
    void anInviteShowsTheTableAndJoiningLetsYouSitDown() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        String code = table.path("inviteCode").asString();

        // Codes are typed by hand too: any case, spaces or dashes.
        String typed = code.substring(0, 3).toLowerCase() + "-" + code.substring(3);
        getAs(bobToken, "/api/private-tables/invites/{code}", typed)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tableId").value(id))
                .andExpect(jsonPath("$.hostName").value(users.findById(alice).orElseThrow().getUsername()))
                .andExpect(jsonPath("$.players").value(0))
                .andExpect(jsonPath("$.member").value(false));

        postAs(bobToken, "/api/private-tables/invites/{code}/join", code)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.host").value(false))
                .andExpect(jsonPath("$.inviteCode").value(code));
        postAs(bobToken, "/api/private-tables/invites/{code}/join", code).andExpect(status().isOk());
        getAs(bobToken, "/api/private-tables/invites/{code}", code).andExpect(jsonPath("$.member").value(true));

        sit(bobToken, id, 1).andExpect(status().isOk()).andExpect(jsonPath("$.yourSeat").value(1));
        assertThat(balance(bob)).isEqualTo(9_500);
        getAs(bobToken, "/api/private-tables").andExpect(jsonPath("$[0].players").value(1));

        getAs(bobToken, "/api/private-tables/invites/{code}", "NOPE22").andExpect(status().isNotFound());
    }

    @Test
    void oneOpenTablePerHost() throws Exception {
        aliceOpensATable();
        create(aliceToken, "{\"name\":\"Another\",\"levelId\":\"low\",\"seats\":6}")
                .andExpect(status().isConflict());
    }

    @Test
    void badSettingsAreRefused() throws Exception {
        create(aliceToken, "{\"name\":\"\",\"levelId\":\"low\",\"seats\":6}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());
        create(aliceToken, "{\"name\":\"" + "x".repeat(41) + "\",\"levelId\":\"low\",\"seats\":6}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());
        create(aliceToken, "{\"name\":\"T\",\"levelId\":\"nope\",\"seats\":6}").andExpect(status().isNotFound());
        create(aliceToken, "{\"name\":\"T\",\"levelId\":\"low\",\"seats\":6,\"speed\":\"glacial\"}")
                .andExpect(status().isNotFound());
        create(aliceToken, "{\"name\":\"T\",\"levelId\":\"low\",\"seats\":1}").andExpect(status().isBadRequest());
        create(aliceToken, "{\"name\":\"T\",\"levelId\":\"low\",\"seats\":10}").andExpect(status().isBadRequest());
        getAs(aliceToken, "/api/private-tables").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aRelaxedTableHasNoClock() throws Exception {
        String body = create(aliceToken, "{\"name\":\"Slow\",\"levelId\":\"micro\",\"seats\":4,\"speed\":\"relaxed\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.speedName").value("Relaxed"))
                .andExpect(jsonPath("$.actionSeconds").value(0))
                .andReturn().getResponse().getContentAsString();
        long id = JSON.readTree(body).path("id").asLong();
        created.add(id);
        getAs(aliceToken, "/api/tables/{id}", id)
                .andExpect(jsonPath("$.speedName").value("Relaxed"))
                .andExpect(jsonPath("$.actionSeconds").value(0));
    }

    @Test
    void aNewLinkStopsTheOldOneButMembersStay() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        String oldCode = table.path("inviteCode").asString();
        postAs(bobToken, "/api/private-tables/invites/{code}/join", oldCode).andExpect(status().isOk());

        postAs(bobToken, "/api/private-tables/{id}/invite-code", id).andExpect(status().isConflict());
        String body = postAs(aliceToken, "/api/private-tables/{id}/invite-code", id)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String newCode = JSON.readTree(body).path("inviteCode").asString();
        assertThat(newCode).isNotEqualTo(oldCode);

        getAs(carolToken, "/api/private-tables/invites/{code}", oldCode).andExpect(status().isNotFound());
        postAs(carolToken, "/api/private-tables/invites/{code}/join", oldCode).andExpect(status().isNotFound());
        getAs(bobToken, "/api/tables/{id}", id).andExpect(status().isOk());
        postAs(carolToken, "/api/private-tables/invites/{code}/join", newCode).andExpect(status().isOk());
    }

    @Test
    void closingAnEmptyTableClosesItAtOnce() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        postAs(bobToken, "/api/private-tables/invites/{code}/join", table.path("inviteCode").asString());

        postAs(bobToken, "/api/private-tables/{id}/close", id).andExpect(status().isConflict());
        postAs(aliceToken, "/api/private-tables/{id}/close", id).andExpect(status().isNoContent());

        getAs(aliceToken, "/api/private-tables").andExpect(jsonPath("$.length()").value(0));
        getAs(bobToken, "/api/private-tables/invites/{code}", table.path("inviteCode").asString())
                .andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT status FROM poker_tables WHERE id = :t").param("t", id).query(String.class)
                .single()).isEqualTo("CLOSED");
        // And the host may open another one.
        String body = create(aliceToken, "{\"name\":\"Round two\",\"levelId\":\"low\",\"seats\":6}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        created.add(JSON.readTree(body).path("id").asLong());
    }

    @Test
    void closingDuringAHandWaitsForItThenCashesEveryoneOut() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        String code = table.path("inviteCode").asString();
        postAs(bobToken, "/api/private-tables/invites/{code}/join", code);
        postAs(carolToken, "/api/private-tables/invites/{code}/join", code);
        sit(aliceToken, id, 0).andExpect(status().isOk());
        sit(bobToken, id, 1).andExpect(status().isOk());
        startHand(id); // alice has the button and acts first heads-up

        postAs(aliceToken, "/api/private-tables/{id}/close", id).andExpect(status().isNoContent());
        getAs(aliceToken, "/api/private-tables/{id}", id).andExpect(jsonPath("$.closing").value(true));
        sit(carolToken, id, 2).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This table is closing"));
        postAs(carolToken, "/api/private-tables/invites/{code}/join", code).andExpect(status().isConflict());

        var closed = service.closeAfterHand(id);
        assertThat(closed).isNotDone();
        mvc.perform(post("/api/tables/{id}/actions", id).header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"FOLD\"}"))
                .andExpect(status().isOk());
        closed.get(10, TimeUnit.SECONDS);

        assertThat(balance(alice)).isEqualTo(9_995);
        assertThat(balance(bob)).isEqualTo(10_005);
        assertThat(jdbc.sql("SELECT count(*) FROM table_seats WHERE table_id = :t").param("t", id)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT status FROM poker_tables WHERE id = :t").param("t", id).query(String.class)
                .single()).isEqualTo("CLOSED");
        assertThat(service.runningTables()).doesNotContain(id);
    }

    private void startHand(long tableId) {
        Deck deck = new Deck();
        List<Card> cards = new ArrayList<>();
        while (deck.remaining() > 0) {
            cards.add(deck.deal());
        }
        TableTestAccess.actor(service, tableId).submit(new StartHand(cards)).join();
    }
}
