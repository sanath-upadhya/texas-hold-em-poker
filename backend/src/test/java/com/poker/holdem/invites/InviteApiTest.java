package com.poker.holdem.invites;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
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

/** Invite links and codes: making and replacing codes, looking them up, and signing up through one. */
@TestPropertySource(properties = "app.friends.max-friends=1")
class InviteApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    private UserEntity alice;
    private String aliceToken;

    @BeforeEach
    void setUp() {
        alice = users.saveAndFlush(new UserEntity("alice", "alice@example.com",
                passwordEncoder.encode("secret-pass-1"), Avatar.FOX));
        aliceToken = tokens.issue(alice);
    }

    @Test
    void aCodeIsMadeOnceAndCanBeReplaced() throws Exception {
        String code = codeOf(mine(aliceToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.joined", hasSize(0))));
        assertThat(code).matches("[A-HJ-NP-Z2-9]{8}");
        assertThat(codeOf(mine(aliceToken))).isEqualTo(code);

        String fresh = codeOf(mvc.perform(post("/api/invites/code").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk()));
        assertThat(fresh).isNotEqualTo(code);
        lookup(code).andExpect(status().isNotFound());
        lookup(fresh).andExpect(status().isOk());
    }

    @Test
    void lookupNeedsNoLoginAndForgivesCaseAndDashes() throws Exception {
        String code = codeOf(mine(aliceToken));
        lookup(code.substring(0, 4).toLowerCase() + "-" + code.substring(4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.avatar").value("FOX"))
                .andExpect(jsonPath("$.tableName").doesNotExist());
        lookup("NOPE2345").andExpect(status().isNotFound());
    }

    @Test
    void lockedOrDeletedInvitersDontInvite() throws Exception {
        String code = codeOf(mine(aliceToken));
        jdbc.sql("UPDATE users SET locked_at = now() WHERE id = :u").param("u", alice.getId()).update();
        lookup(code).andExpect(status().isNotFound());
    }

    @Test
    void signingUpWithACodeMakesYouFriends() throws Exception {
        String code = codeOf(mine(aliceToken));
        String bobToken = signUp("bob", code, null);

        mvc.perform(get("/api/friends").header("Authorization", "Bearer " + bobToken))
                .andExpect(jsonPath("$.friends[0].username").value("alice"));
        mine(aliceToken).andExpect(jsonPath("$.joined", hasSize(1)))
                .andExpect(jsonPath("$.joined[0].username").value("bob"))
                .andExpect(jsonPath("$.joined[0].fromTable").value(false));
    }

    @Test
    void anInviterWithTheMostFriendsGetsARequestInstead() throws Exception {
        UserEntity carol = users.saveAndFlush(new UserEntity("carol", "carol@example.com",
                passwordEncoder.encode("secret-pass-1"), Avatar.CAT));
        jdbc.sql("""
                INSERT INTO friendships (requester_id, addressee_id, status, created_at, accepted_at)
                VALUES (:a, :c, 'ACCEPTED', now(), now())
                """).param("a", alice.getId()).param("c", carol.getId()).update();

        signUp("bob", codeOf(mine(aliceToken)), null);
        mvc.perform(get("/api/friends").header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.friends", hasSize(1)))
                .andExpect(jsonPath("$.received[0].username").value("bob"));
    }

    @Test
    void aWrongTypedCodeIsRefusedBeforeTheEmail() throws Exception {
        start("bob", "WRONG234", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.inviteCode").exists());
        assertThat(emails.sent()).isEmpty();
    }

    @Test
    void aPrivateTableLinkCountsAsAnInviteFromTheHost() throws Exception {
        long tableId = jdbc.sql("""
                INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, min_buy_in, max_buy_in,
                                          host_user_id, invite_code)
                VALUES ('Friday game', 6, 5, 10, 200, 1000, :host, 'ABC234') RETURNING id
                """).param("host", alice.getId()).query(Long.class).single();
        lookup("abc234").andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.tableName").value("Friday game"));

        signUp("bob", null, "ABC234");
        UUID bob = users.findByUsernameIgnoreCase("bob").orElseThrow().getId();
        assertThat(jdbc.sql("SELECT private_table_id FROM referrals WHERE invitee_id = :b").param("b", bob)
                .query(Long.class).single()).isEqualTo(tableId);
        mine(aliceToken).andExpect(jsonPath("$.joined[0].fromTable").value(true));
    }

    @Test
    void aStaleTableCodeIsIgnored() throws Exception {
        String bobToken = signUp("bob", null, "ZZZ999");
        mvc.perform(get("/api/friends").header("Authorization", "Bearer " + bobToken))
                .andExpect(jsonPath("$.friends", hasSize(0)));
        assertThat(jdbc.sql("SELECT count(*) FROM referrals").query(Integer.class).single()).isZero();
    }

    @Test
    void deletedPlayersStayCountedWithoutTheirName() throws Exception {
        String bobToken = signUp("bob", codeOf(mine(aliceToken)), null);
        mvc.perform(post("/api/users/me/delete").header("Authorization", "Bearer " + bobToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"correct-horse\"}"));
        mine(aliceToken).andExpect(jsonPath("$.joined", hasSize(1)))
                .andExpect(jsonPath("$.joined[0].username").doesNotExist());
    }

    @Test
    void yourOwnListNeedsALogin() throws Exception {
        mvc.perform(get("/api/invites")).andExpect(status().isUnauthorized());
    }

    private String signUp(String username, String inviteCode, String tableCode) throws Exception {
        String id = JsonPath.read(start(username, inviteCode, tableCode).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString(), "$.registrationId");
        String body = mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"registrationId\":\"%s\",\"code\":\"%s\"}"
                                .formatted(id, emails.lastCodeFor(username + "@example.com"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private ResultActions start(String username, String inviteCode, String tableCode) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "email": "%s@example.com", "password": "correct-horse", "acceptTerms": true,
                 "inviteCode": %s, "tableInviteCode": %s}""".formatted(username, username, json(inviteCode),
                json(tableCode))));
    }

    private static String json(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private ResultActions mine(String token) throws Exception {
        return mvc.perform(get("/api/invites").header("Authorization", "Bearer " + token));
    }

    private ResultActions lookup(String code) throws Exception {
        return mvc.perform(get("/api/invite-codes/" + code));
    }

    private static String codeOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.code");
    }
}
