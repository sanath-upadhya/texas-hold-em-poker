package com.poker.holdem.table.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.auth.TokenService;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.MutableClock;
import com.poker.holdem.support.SharedPostgres;
import com.poker.holdem.support.TestMailConfig;
import com.poker.holdem.table.TableService;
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
 * Invites by username to a private table against a real Postgres: the host's search, inviting,
 * the invited player's lobby list, joining, declining, cancelling, lapsing and the limits. Not
 * transactional, like {@link PrivateTableApiTest}: rows are deleted afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestMailConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
    "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
    "app.tables.next-hand-delay=1h",
    "app.tables.action-timeout=1h",
    "app.private-tables.empty-close-after=1000d",
    "app.private-tables.max-waiting-invites=2",
    "app.private-tables.invite-poll-interval=30s"
})
class PrivateTableInviteApiTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired TableService service;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;

    private String suffix;
    private UUID alice;
    private UUID bob;
    private UUID carol;
    private UUID dave;
    private String aliceToken;
    private String bobToken;
    private String carolToken;
    private final List<Long> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock.reset();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = createUser("alice" + suffix);
        bob = createUser("bob" + suffix);
        carol = createUser("carol" + suffix);
        dave = createUser("dave" + suffix);
        aliceToken = tokens.issue(users.findById(alice).orElseThrow());
        bobToken = tokens.issue(users.findById(bob).orElseThrow());
        carolToken = tokens.issue(users.findById(carol).orElseThrow());
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        List<UUID> people = List.of(alice, bob, carol, dave);
        created.addAll(jdbc.sql("SELECT id FROM poker_tables WHERE host_user_id IN (:u)").param("u", people)
                .query(Long.class).list());
        for (long id : created) {
            service.close(id);
            jdbc.sql("DELETE FROM table_commands WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM table_seats WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM table_leases WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM chip_transactions WHERE table_id = :t").param("t", id).update();
            jdbc.sql("DELETE FROM poker_tables WHERE id = :t").param("t", id).update();
        }
        jdbc.sql("DELETE FROM friendships WHERE requester_id IN (:u) OR addressee_id IN (:u)").param("u", people)
                .update();
        jdbc.sql("DELETE FROM chip_transactions WHERE user_id IN (:u)").param("u", people).update();
        jdbc.sql("DELETE FROM users WHERE id IN (:u)").param("u", people).update();
    }

    private UUID createUser(String name) {
        return tx.execute(s -> {
            UserEntity user = new UserEntity(name, name + "@example.com", "not-a-real-hash", Avatar.FOX);
            user.credit(10_000);
            return users.save(user).getId();
        });
    }

    /** Alice opens a 6-seat table at the low blinds; returns it. */
    private JsonNode aliceOpensATable() throws Exception {
        String body = mvc.perform(post("/api/private-tables").header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Friday night\",\"levelId\":\"low\",\"seats\":6}"))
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

    private ResultActions invite(String token, long tableId, String username) throws Exception {
        return mvc.perform(post("/api/private-tables/{id}/invites", tableId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"" + username + "\"}"));
    }

    private long inviteId(String token, long tableId, String username) throws Exception {
        String body = invite(token, tableId, username).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).path("id").asLong();
    }

    @Test
    void theHostFindsPlayersByTheStartOfTheirUsername() throws Exception {
        long id = aliceOpensATable().path("id").asLong();

        getAs(aliceToken, "/api/private-tables/{id}/players?q={q}", id, "BOB" + suffix.substring(0, 3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("bob" + suffix))
                .andExpect(jsonPath("$[0].avatar").value("FOX"))
                .andExpect(jsonPath("$[0].member").value(false))
                .andExpect(jsonPath("$[0].invited").value(false));
        // Never the host herself.
        getAs(aliceToken, "/api/private-tables/{id}/players?q={q}", id, "alice" + suffix)
                .andExpect(jsonPath("$.length()").value(0));
        // LIKE wildcards are plain letters.
        getAs(aliceToken, "/api/private-tables/{id}/players?q={q}", id, "b%" + suffix)
                .andExpect(jsonPath("$.length()").value(0));
        getAs(aliceToken, "/api/private-tables/{id}/players?q=b", id)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.q").exists());
    }

    @Test
    void theInvitedPlayerSeesTheInviteAndJoinsTheTable() throws Exception {
        long id = aliceOpensATable().path("id").asLong();
        getAs(bobToken, "/api/private-tables/invitations")
                .andExpect(jsonPath("$.pollSeconds").value(30))
                .andExpect(jsonPath("$.invites.length()").value(0));

        // Any letter case finds the player.
        invite(aliceToken, id, "BOB" + suffix.toUpperCase())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("bob" + suffix))
                .andExpect(jsonPath("$.status").value("WAITING"));
        getAs(aliceToken, "/api/private-tables/{id}/players?q={q}", id, "bob" + suffix)
                .andExpect(jsonPath("$[0].invited").value(true));

        String body = getAs(bobToken, "/api/private-tables/invitations")
                .andExpect(jsonPath("$.invites.length()").value(1))
                .andExpect(jsonPath("$.invites[0].invitedBy").value("alice" + suffix))
                .andExpect(jsonPath("$.invites[0].invitedByAvatar").value("FOX"))
                .andExpect(jsonPath("$.invites[0].tableId").value(id))
                .andExpect(jsonPath("$.invites[0].name").value("Friday night"))
                .andExpect(jsonPath("$.invites[0].bigBlind").value(10))
                .andExpect(jsonPath("$.invites[0].players").value(0))
                .andExpect(jsonPath("$.invites[0].speedName").value("Normal"))
                .andReturn().getResponse().getContentAsString();
        long inviteId = JSON.readTree(body).path("invites").path(0).path("id").asLong();
        // Invited isn't joined: the table stays hidden until Bob accepts.
        getAs(bobToken, "/api/tables/{id}", id).andExpect(status().isNotFound());
        // Nobody else can answer Bob's invite.
        postAs(carolToken, "/api/private-tables/invitations/{i}/accept", inviteId).andExpect(status().isNotFound());

        postAs(bobToken, "/api/private-tables/invitations/{i}/accept", inviteId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.host").value(false));
        getAs(bobToken, "/api/tables/{id}", id).andExpect(status().isOk());
        getAs(bobToken, "/api/private-tables").andExpect(jsonPath("$[0].id").value(id));
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(0));
        getAs(aliceToken, "/api/private-tables/{id}/invites", id)
                .andExpect(jsonPath("$[0].username").value("bob" + suffix))
                .andExpect(jsonPath("$[0].status").value("JOINED"));
        getAs(aliceToken, "/api/private-tables/{id}/players?q={q}", id, "bob" + suffix)
                .andExpect(jsonPath("$[0].member").value(true));
        invite(aliceToken, id, "bob" + suffix).andExpect(status().isConflict());
    }

    @Test
    void anInviteStillWorksAfterANewLink() throws Exception {
        long id = aliceOpensATable().path("id").asLong();
        long inviteId = inviteId(aliceToken, id, "bob" + suffix);
        postAs(aliceToken, "/api/private-tables/{id}/invite-code", id).andExpect(status().isOk());

        postAs(bobToken, "/api/private-tables/invitations/{i}/accept", inviteId).andExpect(status().isOk());
    }

    @Test
    void joiningWithTheLinkCountsAsJoined() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        inviteId(aliceToken, id, "bob" + suffix);
        postAs(bobToken, "/api/private-tables/invites/{code}/join", table.path("inviteCode").asString())
                .andExpect(status().isOk());

        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(0));
        getAs(aliceToken, "/api/private-tables/{id}/invites", id)
                .andExpect(jsonPath("$[0].status").value("JOINED"));
    }

    @Test
    void aDeclinedInviteDisappearsAndCanBeSentAgain() throws Exception {
        long id = aliceOpensATable().path("id").asLong();
        long inviteId = inviteId(aliceToken, id, "bob" + suffix);

        postAs(bobToken, "/api/private-tables/invitations/{i}/decline", inviteId).andExpect(status().isNoContent());
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(0));
        getAs(aliceToken, "/api/private-tables/{id}/invites", id)
                .andExpect(jsonPath("$[0].status").value("DECLINED"));
        postAs(bobToken, "/api/private-tables/invitations/{i}/accept", inviteId).andExpect(status().isNotFound());

        invite(aliceToken, id, "bob" + suffix)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING"));
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(1));
    }

    @Test
    void anUnansweredInviteLapsesAfterADay() throws Exception {
        long id = aliceOpensATable().path("id").asLong();
        long inviteId = inviteId(aliceToken, id, "bob" + suffix);

        clock.advance(Duration.ofHours(23));
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(1));
        clock.advance(Duration.ofHours(1));
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(0));
        postAs(bobToken, "/api/private-tables/invitations/{i}/accept", inviteId).andExpect(status().isNotFound());
        getAs(aliceToken, "/api/private-tables/{id}/invites", id)
                .andExpect(jsonPath("$[0].status").value("EXPIRED"));

        invite(aliceToken, id, "bob" + suffix).andExpect(jsonPath("$.status").value("WAITING"));
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(1));
    }

    @Test
    void theHostCanTakeBackAnInvite() throws Exception {
        long id = aliceOpensATable().path("id").asLong();
        long inviteId = inviteId(aliceToken, id, "bob" + suffix);

        mvc.perform(delete("/api/private-tables/{id}/invites/{i}", id, inviteId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNoContent());
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(0));
        postAs(bobToken, "/api/private-tables/invitations/{i}/accept", inviteId).andExpect(status().isNotFound());
        getAs(aliceToken, "/api/private-tables/{id}/invites", id).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void wrongPlayersAndTooManyInvitesAreRefused() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();

        invite(aliceToken, id, "nobody" + suffix)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.username").exists());
        invite(aliceToken, id, "alice" + suffix)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.username").value("That's you"));

        // At most two waiting (this test's limit); inviting a waiting player again doesn't count.
        inviteId(aliceToken, id, "bob" + suffix);
        inviteId(aliceToken, id, "carol" + suffix);
        invite(aliceToken, id, "bob" + suffix).andExpect(status().isCreated());
        invite(aliceToken, id, "dave" + suffix).andExpect(status().isConflict());
        // Once one is answered there's room again.
        postAs(carolToken, "/api/private-tables/invites/{code}/join", table.path("inviteCode").asString())
                .andExpect(status().isOk());
        invite(aliceToken, id, "dave" + suffix).andExpect(status().isCreated());
    }

    @Test
    void onlyTheHostInvites() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        postAs(bobToken, "/api/private-tables/invites/{code}/join", table.path("inviteCode").asString())
                .andExpect(status().isOk());

        invite(bobToken, id, "carol" + suffix).andExpect(status().isConflict());
        getAs(bobToken, "/api/private-tables/{id}/invites", id).andExpect(status().isConflict());
        getAs(bobToken, "/api/private-tables/{id}/players?q={q}", id, "carol" + suffix)
                .andExpect(status().isConflict());
        // Not a member at all: the table doesn't exist for them.
        invite(carolToken, id, "dave" + suffix).andExpect(status().isNotFound());
    }

    @Test
    void hostSeesTheirFriendsWithHowEachStands() throws Exception {
        JsonNode table = aliceOpensATable();
        long id = table.path("id").asLong();
        friends(alice, bob, "ACCEPTED");
        friends(carol, alice, "ACCEPTED");
        friends(alice, dave, "PENDING");
        postAs(bobToken, "/api/private-tables/invites/{code}/join", table.path("inviteCode").asString())
                .andExpect(status().isOk());
        invite(aliceToken, id, "carol" + suffix).andExpect(status().isCreated());

        getAs(aliceToken, "/api/private-tables/{id}/friends", id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].username").value("bob" + suffix))
                .andExpect(jsonPath("$[0].member").value(true))
                .andExpect(jsonPath("$[0].invited").value(false))
                .andExpect(jsonPath("$[0].online").value(true)) // bob just used the app
                .andExpect(jsonPath("$[1].username").value("carol" + suffix))
                .andExpect(jsonPath("$[1].member").value(false))
                .andExpect(jsonPath("$[1].invited").value(true))
                .andExpect(jsonPath("$[1].online").value(false));
        // Only the host: a member gets 409, anyone else 404.
        getAs(bobToken, "/api/private-tables/{id}/friends", id).andExpect(status().isConflict());
        getAs(carolToken, "/api/private-tables/{id}/friends", id).andExpect(status().isNotFound());
    }

    private void friends(UUID from, UUID to, String status) {
        jdbc.sql("""
                INSERT INTO friendships (requester_id, addressee_id, status, created_at, accepted_at)
                VALUES (:a, :b, :s, now(), CASE WHEN :s = 'ACCEPTED' THEN now() END)
                """).param("a", from).param("b", to).param("s", status).update();
    }

    @Test
    void invitesToAClosedTableDisappear() throws Exception {
        long id = aliceOpensATable().path("id").asLong();
        long inviteId = inviteId(aliceToken, id, "bob" + suffix);

        postAs(aliceToken, "/api/private-tables/{id}/close", id).andExpect(status().isNoContent());
        getAs(bobToken, "/api/private-tables/invitations").andExpect(jsonPath("$.invites.length()").value(0));
        postAs(bobToken, "/api/private-tables/invitations/{i}/accept", inviteId).andExpect(status().isNotFound());
    }
}
