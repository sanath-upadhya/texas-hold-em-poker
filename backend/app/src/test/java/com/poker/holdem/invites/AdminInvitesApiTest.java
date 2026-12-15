package com.poker.holdem.invites;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.auth.TokenService;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Admin › Invites: held bonuses allowed or denied, paused codes, a player's invites, analytics. */
@TestPropertySource(properties = {"app.invites.hands-needed=5", "app.invites.code-pause-sign-ups=3"})
class AdminInvitesApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired InviteBonuses bonuses;

    private UserEntity alice;
    private String aliceToken;
    private String adminToken;
    private UUID adminId;
    private String code;
    private long tableId;
    private int handNumber;

    @BeforeEach
    void setUp() throws Exception {
        alice = users.saveAndFlush(new UserEntity("alice", "alice@example.com",
                passwordEncoder.encode("secret-pass-1"), Avatar.FOX));
        aliceToken = tokens.issue(alice);
        UserEntity admin = new UserEntity("root", "root@example.com", passwordEncoder.encode("secret-pass-1"),
                Avatar.OWL);
        admin = users.saveAndFlush(admin);
        adminId = admin.getId();
        jdbc.sql("UPDATE users SET role = 'ADMIN' WHERE id = :a").param("a", adminId).update();
        adminToken = tokens.issue(admin);
        code = JsonPath.read(mvc.perform(get("/api/invites").header("Authorization", "Bearer " + aliceToken))
                .andReturn().getResponse().getContentAsString(), "$.code");
        tableId = jdbc.sql("""
                INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, min_buy_in, max_buy_in)
                VALUES ('Test table', 6, 5, 10, 200, 1000) RETURNING id
                """).query(Long.class).single();
    }

    @Test
    void anAllowedHeldBonusIsPaidAtOnceWhenTheHandsArePlayed() throws Exception {
        UUID bob = signUp("bob");
        hold(bob);
        playHands(5, bob);
        bonuses.sweep();
        assertThat(balance(alice.getId())).isZero();
        overview().andExpect(jsonPath("$.held.length()").value(1))
                .andExpect(jsonPath("$.held[0].inviter").value("alice"))
                .andExpect(jsonPath("$.held[0].player").value("bob"))
                .andExpect(jsonPath("$.held[0].reason").value("SAME_IP"))
                .andExpect(jsonPath("$.held[0].hands").value(5))
                .andExpect(jsonPath("$.topInviters[0].username").value("alice"))
                .andExpect(jsonPath("$.topInviters[0].signUps").value(1));

        send("/api/admin/invites/" + bob + "/allow", "{\"reason\": \"Flatmates\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PAID"))
                .andExpect(jsonPath("$.invites.held.length()").value(0))
                .andExpect(jsonPath("$.invites.topInviters[0].paid").value(1))
                .andExpect(jsonPath("$.invites.topInviters[0].chips").value(2000));
        assertThat(balance(alice.getId())).isEqualTo(2000);
        log().andExpect(jsonPath("$.actions[0].action").value("INVITE_ALLOW"))
                .andExpect(jsonPath("$.actions[0].target").value("alice"))
                .andExpect(jsonPath("$.actions[0].detail").value("(invited bob, paid)"))
                .andExpect(jsonPath("$.actions[0].reason").value("Flatmates"));
        player("alice").andExpect(jsonPath("$.invites[0].state").value("PAID"))
                .andExpect(jsonPath("$.invites[0].decidedBy").value("root"))
                .andExpect(jsonPath("$.earnedChips").value(2000));
        player("bob").andExpect(jsonPath("$.invitedBy.username").value("alice"))
                .andExpect(jsonPath("$.invitedBy.state").value("PAID"));
        // Decided once.
        send("/api/admin/invites/" + bob + "/allow", "{}").andExpect(status().isConflict());
    }

    @Test
    void anAllowedBonusWithoutTheHandsWaitsForThem() throws Exception {
        UUID bob = signUp("bob");
        hold(bob);
        send("/api/admin/invites/" + bob + "/allow", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WAITING"));
        assertThat(state(bob)).isEqualTo("WAITING");
        playHands(5, bob);
        bonuses.sweep();
        assertThat(balance(alice.getId())).isEqualTo(2000);
    }

    @Test
    void aDeniedBonusIsNeverPaidAndNeedsAReason() throws Exception {
        UUID bob = signUp("bob");
        hold(bob);
        send("/api/admin/invites/" + bob + "/deny", "{\"reason\": \" \"}").andExpect(status().isBadRequest());
        send("/api/admin/invites/" + bob + "/deny", "{\"reason\": \"Same person\"}").andExpect(status().isOk());
        playHands(5, bob);
        bonuses.sweep();
        assertThat(balance(alice.getId())).isZero();
        assertThat(state(bob)).isEqualTo("NOT_PAID");
        mvc.perform(get("/api/invites").header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.joined[0].reason").value("DENIED"));
        log().andExpect(jsonPath("$.actions[0].action").value("INVITE_DENY"))
                .andExpect(jsonPath("$.actions[0].detail").value("(invited bob)"));
    }

    @Test
    void adminsCantDecideTheirOwnInvites() throws Exception {
        String adminCode = JsonPath.read(mvc.perform(get("/api/invites").header("Authorization", "Bearer " + adminToken))
                .andReturn().getResponse().getContentAsString(), "$.code");
        code = adminCode;
        UUID bob = signUp("bob");
        hold(bob);
        overview().andExpect(jsonPath("$.held[0].self").value(true));
        send("/api/admin/invites/" + bob + "/allow", "{}").andExpect(status().isConflict());
        send("/api/admin/invites/" + UUID.randomUUID() + "/allow", "{}").andExpect(status().isNotFound());
        send("/api/admin/invites/not-an-id/deny", "{\"reason\": \"x\"}").andExpect(status().isNotFound());
    }

    @Test
    void aCodeWithTooManySignUpsIsPausedUntilUnpaused() throws Exception {
        signUp("bob");
        signUp("carol");
        signUp("dave");
        mvc.perform(get("/api/invite-codes/" + code)).andExpect(status().isNotFound());
        mvc.perform(get("/api/invites").header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.paused").value(true));
        overview().andExpect(jsonPath("$.pausedCodes[0].username").value("alice"))
                .andExpect(jsonPath("$.pausedCodes[0].signUps").value(3));
        // A new code stays paused.
        String newCode = JsonPath.read(mvc.perform(post("/api/invites/code")
                .header("Authorization", "Bearer " + aliceToken)).andReturn().getResponse().getContentAsString(),
                "$.code");
        mvc.perform(get("/api/invite-codes/" + newCode)).andExpect(status().isNotFound());

        send("/api/admin/users/alice/invite-code/unpause", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.pausedAt").doesNotExist());
        mvc.perform(get("/api/invite-codes/" + newCode)).andExpect(status().isOk());
        send("/api/admin/users/alice/invite-code/unpause", "{}").andExpect(status().isConflict());
        // Counting starts again after the unpause.
        code = newCode;
        signUp("erin");
        mvc.perform(get("/api/invite-codes/" + newCode)).andExpect(status().isOk());
        log().andExpect(jsonPath("$.actions[0].action").value("INVITE_CODE_UNPAUSE"));
    }

    @Test
    void anAdminCanResetAPlayersCode() throws Exception {
        String reset = JsonPath.read(send("/api/admin/users/alice/invite-code/reset", "{\"reason\": \"Posted publicly\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.code");
        assertThat(reset).isNotEqualTo(code);
        mvc.perform(get("/api/invite-codes/" + code)).andExpect(status().isNotFound());
        log().andExpect(jsonPath("$.actions[0].action").value("INVITE_CODE_RESET"))
                .andExpect(jsonPath("$.actions[0].reason").value("Posted publicly"));
        send("/api/admin/users/nobody/invite-code/reset", "{}").andExpect(status().isNotFound());
    }

    @Test
    void playersCantUseTheAdminInvitesApi() throws Exception {
        mvc.perform(get("/api/admin/invites").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void analyticsCountsInviteSignUpsAndBonuses() throws Exception {
        UUID bob = signUp("bob");
        UUID carol = signUp("carol");
        hold(carol);
        playHands(5, bob);
        bonuses.sweep();
        mvc.perform(get("/api/analytics/summary").param("days", "7").param("tz", "UTC")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invites.signUps").value(2))
                .andExpect(jsonPath("$.invites.paid").value(1))
                .andExpect(jsonPath("$.invites.chipsPaid").value(2000))
                .andExpect(jsonPath("$.invites.heldNow").value(1))
                .andExpect(jsonPath("$.daily[6].inviteSignUps").value(2));
    }

    private void hold(UUID invitee) {
        jdbc.sql("UPDATE referrals SET state = 'HELD', reason = 'SAME_IP' WHERE invitee_id = :n")
                .param("n", invitee).update();
    }

    private String state(UUID invitee) {
        return jdbc.sql("SELECT state FROM referrals WHERE invitee_id = :n").param("n", invitee)
                .query(String.class).single();
    }

    private void playHands(int count, UUID... players) {
        for (int n = 0; n < count; n++) {
            long hand = jdbc.sql("""
                    INSERT INTO hands (table_id, hand_number, dealer_seat, small_blind, big_blind, started_at, ended_at)
                    VALUES (:t, :n, 0, 5, 10, :at, :at) RETURNING id
                    """).param("t", tableId).param("n", ++handNumber)
                    .param("at", Timestamp.from(clock.instant().plusSeconds(handNumber)))
                    .query(Long.class).single();
            for (int seat = 0; seat < players.length; seat++) {
                jdbc.sql("""
                        INSERT INTO hand_players (hand_id, user_id, seat_index, starting_stack, final_status, net_result)
                        VALUES (:h, :u, :s, 1000, 'FOLDED', 0)
                        """).param("h", hand).param("u", players[seat]).param("s", seat).update();
            }
        }
    }

    private long balance(UUID user) {
        return jdbc.sql("SELECT chip_balance FROM users WHERE id = :u").param("u", user).query(Long.class).single();
    }

    private UUID signUp(String username) throws Exception {
        String email = username + "@example.com";
        String id = JsonPath.read(mvc.perform(post("/api/auth/register")
                        .with(r -> { r.setRemoteAddr("10.0.1." + username.length()); return r; })
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"username": "%s", "email": "%s", "password": "correct-horse", "acceptTerms": true,
                                 "inviteCode": "%s"}""".formatted(username, email, code)))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString(), "$.registrationId");
        String body = mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"registrationId\":\"%s\",\"code\":\"%s\"}"
                                .formatted(id, emails.lastCodeFor(email))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.user.id"));
    }

    private ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions overview() throws Exception {
        return mvc.perform(get("/api/admin/invites").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private ResultActions player(String username) throws Exception {
        return mvc.perform(get("/api/admin/users/" + username + "/invites")
                .header("Authorization", "Bearer " + adminToken)).andExpect(status().isOk());
    }

    private ResultActions log() throws Exception {
        return mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + adminToken));
    }
}
