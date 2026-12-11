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
import java.time.Duration;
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

/** The invite bonus: hands counted, paid, held, refused, capped, expired, and the lobby notices. */
@TestPropertySource(properties = {"app.invites.monthly-cap=2", "app.invites.hands-needed=5"})
class InviteBonusApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired InviteBonuses bonuses;

    private UserEntity alice;
    private String aliceToken;
    private String code;
    private long tableId;
    private int handNumber;

    @BeforeEach
    void setUp() throws Exception {
        alice = users.saveAndFlush(new UserEntity("alice", "alice@gmail.com",
                passwordEncoder.encode("secret-pass-1"), Avatar.FOX));
        aliceToken = tokens.issue(alice);
        code = JsonPath.read(mine().andReturn().getResponse().getContentAsString(), "$.code");
        tableId = jdbc.sql("""
                INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, min_buy_in, max_buy_in)
                VALUES ('Test table', 6, 5, 10, 200, 1000) RETURNING id
                """).query(Long.class).single();
    }

    @Test
    void theInviterIsPaidOnceTheNewPlayerHasPlayedFiveHands() throws Exception {
        UUID bob = signUp("bob", "10.0.0.2");
        mine().andExpect(jsonPath("$.joined[0].bonus").value("WAITING"))
                .andExpect(jsonPath("$.bonusChips").value(2000))
                .andExpect(jsonPath("$.handsNeeded").value(5));
        notices().andExpect(jsonPath("$.notices[0].kind").value("JOINED"))
                .andExpect(jsonPath("$.notices[0].username").value("bob"));

        playHands(4, bob);
        bonuses.sweep();
        mine().andExpect(jsonPath("$.joined[0].bonus").value("WAITING"))
                .andExpect(jsonPath("$.joined[0].handsPlayed").value(4));
        assertThat(balance(alice.getId())).isZero();

        playHands(1, bob);
        bonuses.sweep();
        assertThat(balance(alice.getId())).isEqualTo(2000);
        assertThat(jdbc.sql("""
                SELECT note FROM chip_transactions WHERE user_id = :a AND type = 'INVITE_BONUS'
                """).param("a", alice.getId()).query(String.class).single()).isEqualTo("Invited bob");
        mine().andExpect(jsonPath("$.joined[0].bonus").value("PAID"))
                .andExpect(jsonPath("$.joined[0].bonusChips").value(2000))
                .andExpect(jsonPath("$.paidThisMonth").value(1))
                .andExpect(jsonPath("$.earnedChips").value(2000));
        notices().andExpect(jsonPath("$.notices.length()").value(1))
                .andExpect(jsonPath("$.notices[0].kind").value("PAID"))
                .andExpect(jsonPath("$.notices[0].chips").value(2000));

        mvc.perform(post("/api/invites/notices/dismiss").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNoContent());
        notices().andExpect(jsonPath("$.notices.length()").value(0));
        // Paid once only.
        bonuses.sweep();
        assertThat(balance(alice.getId())).isEqualTo(2000);
    }

    @Test
    void handsWithTheInviterDontCount() throws Exception {
        UUID bob = signUp("bob", "10.0.0.2");
        playHands(5, bob, alice.getId());
        bonuses.sweep();
        mine().andExpect(jsonPath("$.joined[0].bonus").value("WAITING"))
                .andExpect(jsonPath("$.joined[0].handsPlayed").value(0));
    }

    @Test
    void theSameEmailUnderAnotherSpellingPaysNothing() throws Exception {
        UUID bob = signUp("bob", "A.Lice+poker@googlemail.com", "10.0.0.2");
        playHands(5, bob);
        bonuses.sweep();
        mine().andExpect(jsonPath("$.joined[0].bonus").value("NOT_PAID"))
                .andExpect(jsonPath("$.joined[0].reason").value("SELF"));
        assertThat(balance(alice.getId())).isZero();
    }

    @Test
    void aSignUpFromTheInvitersLoginAddressIsHeldWithoutSayingWhy() throws Exception {
        mvc.perform(post("/api/auth/login").with(r -> { r.setRemoteAddr("10.0.0.7"); return r; })
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"login": "alice", "password": "secret-pass-1"}"""))
                .andExpect(status().isOk());
        UUID bob = signUp("bob", "10.0.0.7");
        playHands(5, bob);
        bonuses.sweep();
        mine().andExpect(jsonPath("$.joined[0].bonus").value("HELD"))
                .andExpect(jsonPath("$.joined[0].reason").doesNotExist());
        assertThat(jdbc.sql("SELECT reason FROM referrals WHERE invitee_id = :b").param("b", bob)
                .query(String.class).single()).isEqualTo("SAME_IP");
        assertThat(balance(alice.getId())).isZero();
    }

    @Test
    void manyInviteSignUpsFromOneAddressAreAllHeld() throws Exception {
        signUp("bob", "10.0.0.9");
        signUp("carol", "10.0.0.9");
        mine().andExpect(jsonPath("$.joined[0].bonus").value("WAITING"));
        signUp("dave", "10.0.0.9");
        mine().andExpect(jsonPath("$.joined[0].bonus").value("HELD"))
                .andExpect(jsonPath("$.joined[1].bonus").value("HELD"))
                .andExpect(jsonPath("$.joined[2].bonus").value("HELD"));
    }

    @Test
    void theMonthlyCapStopsFurtherBonuses() throws Exception {
        UUID bob = signUp("bob", "10.0.1.1");
        UUID carol = signUp("carol", "10.0.1.2");
        UUID dave = signUp("dave", "10.0.1.3");
        playHands(5, bob, carol, dave);
        bonuses.sweep();
        assertThat(balance(alice.getId())).isEqualTo(4000);
        assertThat(jdbc.sql("SELECT reason FROM referrals WHERE invitee_id = :d").param("d", dave)
                .query(String.class).single()).isEqualTo("CAP");
    }

    @Test
    void anInviteWithoutEnoughHandsExpires() throws Exception {
        UUID bob = signUp("bob", "10.0.0.2");
        playHands(2, bob);
        clock.advance(Duration.ofDays(31));
        bonuses.sweep();
        mine().andExpect(jsonPath("$.joined[0].bonus").value("EXPIRED"))
                .andExpect(jsonPath("$.joined[0].handsPlayed").value(2));
    }

    @Test
    void aLockedInviterIsNotPaid() throws Exception {
        UUID bob = signUp("bob", "10.0.0.2");
        playHands(5, bob);
        jdbc.sql("UPDATE users SET locked_at = now() WHERE id = :a").param("a", alice.getId()).update();
        bonuses.sweep();
        assertThat(jdbc.sql("SELECT state || '/' || reason FROM referrals WHERE invitee_id = :b").param("b", bob)
                .query(String.class).single()).isEqualTo("NOT_PAID/INVITER_GONE");
    }

    @Test
    void addressHashesAreClearedAfterRetention() throws Exception {
        UUID bob = signUp("bob", "10.0.0.2");
        assertThat(jdbc.sql("SELECT signup_ip_hash FROM referrals WHERE invitee_id = :b").param("b", bob)
                .query(String.class).single()).hasSize(64).doesNotContain("10.0.0.2");
        clock.advance(Duration.ofDays(91));
        bonuses.sweep();
        assertThat(jdbc.sql("SELECT count(*) FROM referrals WHERE signup_ip_hash IS NOT NULL")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void normalisedEmails() {
        assertThat(InviteBonuses.normalizeEmail("A.Lice+x@GoogleMail.com")).isEqualTo("alice@gmail.com");
        assertThat(InviteBonuses.normalizeEmail("a.lice+x@example.com")).isEqualTo("a.lice@example.com");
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

    private UUID signUp(String username, String ip) throws Exception {
        return signUp(username, username + "@example.com", ip);
    }

    private UUID signUp(String username, String email, String ip) throws Exception {
        String id = JsonPath.read(mvc.perform(post("/api/auth/register").with(r -> { r.setRemoteAddr(ip); return r; })
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"username": "%s", "email": "%s", "password": "correct-horse", "acceptTerms": true,
                                 "inviteCode": "%s"}""".formatted(username, email, code)))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString(), "$.registrationId");
        String body = mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"registrationId\":\"%s\",\"code\":\"%s\"}"
                                .formatted(id, emails.lastCodeFor(email.toLowerCase()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.user.id"));
    }

    private ResultActions mine() throws Exception {
        return mvc.perform(get("/api/invites").header("Authorization", "Bearer " + aliceToken));
    }

    private ResultActions notices() throws Exception {
        return mvc.perform(get("/api/invites/notices").header("Authorization", "Bearer " + aliceToken));
    }
}
