package com.poker.holdem.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class CoachApiTest extends ApiTestBase {

    /**
     * alice (seat 0, small blind) limps, check-calls the flop bet, checks the turn and calls the
     * river bet, then loses at showdown to the Hard bot; the Easy bot folds the flop.
     */
    private static final String CALLING_STATION_HAND = """
            {"format": 1, "smallBlind": 5, "bigBlind": 10, "speed": "NORMAL", "button": 2,
             "board": ["Kh", "7d", "2c", "9s", "3h"],
             "seats": [
               {"seat": 0, "human": true, "startingStack": 1000, "endingStack": 940, "cards": ["Qs", "Js"],
                "outcome": "SHOWDOWN", "handRank": "HIGH_CARD"},
               {"seat": 1, "human": false, "difficulty": "HARD", "style": 50, "brain": "TUNED", "paramsVersion": 3,
                "startingStack": 1000, "endingStack": 1070, "cards": ["Ac", "Kd"], "outcome": "SHOWDOWN",
                "handRank": "ONE_PAIR"},
               {"seat": 2, "human": false, "difficulty": "EASY", "style": 50, "brain": "RULES", "paramsVersion": 0,
                "startingStack": 1000, "endingStack": 990, "cards": ["8c", "8d"], "outcome": "FOLDED"}
             ],
             "actions": [
               {"seat": 0, "street": "PRE_FLOP", "type": "SMALL_BLIND", "amount": 5, "streetTotal": 5},
               {"seat": 1, "street": "PRE_FLOP", "type": "BIG_BLIND", "amount": 10, "streetTotal": 10},
               {"seat": 2, "street": "PRE_FLOP", "type": "CALL", "amount": 10, "streetTotal": 10},
               {"seat": 0, "street": "PRE_FLOP", "type": "CALL", "amount": 5, "streetTotal": 10},
               {"seat": 1, "street": "PRE_FLOP", "type": "CHECK", "amount": 0, "streetTotal": 10},
               {"seat": 0, "street": "FLOP", "type": "CHECK", "amount": 0, "streetTotal": 0},
               {"seat": 1, "street": "FLOP", "type": "BET", "amount": 20, "streetTotal": 20},
               {"seat": 2, "street": "FLOP", "type": "FOLD", "amount": 0, "streetTotal": 20},
               {"seat": 0, "street": "FLOP", "type": "CALL", "amount": 20, "streetTotal": 20},
               {"seat": 0, "street": "TURN", "type": "CHECK", "amount": 0, "streetTotal": 0},
               {"seat": 1, "street": "TURN", "type": "CHECK", "amount": 0, "streetTotal": 0},
               {"seat": 0, "street": "RIVER", "type": "CHECK", "amount": 0, "streetTotal": 0},
               {"seat": 1, "street": "RIVER", "type": "BET", "amount": 30, "streetTotal": 30},
               {"seat": 0, "street": "RIVER", "type": "CALL", "amount": 30, "streetTotal": 30}
             ]}""";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JdbcClient jdbc;

    private String aliceToken;
    private UUID alice;

    @BeforeEach
    void setUp() throws Exception {
        aliceToken = register("alice");
        alice = users.findByUsernameIgnoreCase("alice").orElseThrow().getId();
    }

    @Test
    void reportsStyleLeaksAndTrendFromPracticeHands() throws Exception {
        long newest = 0;
        for (int i = 40; i > 0; i--) {
            newest = insertPracticeHand(alice, clock.instant().minus(Duration.ofHours(i * 3L)));
        }

        String body = coach(aliceToken, "?source=both&period=all")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("BOTH"))
                .andExpect(jsonPath("$.period").value("ALL"))
                .andExpect(jsonPath("$.hands").value(40))
                .andExpect(jsonPath("$.minHands").value(30))
                .andExpect(jsonPath("$.style").value("LOOSE_PASSIVE"))
                .andExpect(jsonPath("$.bb100").value(-600.0))
                .andExpect(jsonPath("$.numbers[?(@.key == 'VPIP')].value").value(100.0))
                .andExpect(jsonPath("$.numbers[?(@.key == 'PFR')].value").value(0.0))
                .andExpect(jsonPath("$.compare.real.hands").value(0))
                .andExpect(jsonPath("$.compare.practice.hands").value(40))
                .andExpect(jsonPath("$.trend.length()").value(12))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<java.util.List<String>>read(body, "$.leaks[*].code")).contains("CALLS_MORE_THAN_RAISES");
        assertThat(JsonPath.<Integer>read(body, "$.leaks[0].examples[0].handId")).isEqualTo((int) -newest);
        assertThat(JsonPath.<Boolean>read(body, "$.leaks[0].examples[0].practice")).isTrue();
        assertThat(JsonPath.<Integer>read(body, "$.trend[11].hands")
                + JsonPath.<Integer>read(body, "$.trend[10].hands")).isEqualTo(40);

        // Real hands only: nothing yet.
        coach(aliceToken, "")
                .andExpect(jsonPath("$.source").value("REAL"))
                .andExpect(jsonPath("$.period").value("90"))
                .andExpect(jsonPath("$.hands").value(0))
                .andExpect(jsonPath("$.style").isEmpty())
                .andExpect(jsonPath("$.leaks.length()").value(0))
                .andExpect(jsonPath("$.compare.practice.hands").value(40));
    }

    @Test
    void periodLeavesOutOlderHands() throws Exception {
        insertPracticeHand(alice, clock.instant().minus(Duration.ofDays(40)));
        insertPracticeHand(alice, clock.instant().minus(Duration.ofDays(2)));

        coach(aliceToken, "?source=practice&period=30").andExpect(jsonPath("$.hands").value(1));
        coach(aliceToken, "?source=practice&period=90").andExpect(jsonPath("$.hands").value(2));
    }

    @Test
    void refusesUnknownSourceOrPeriodAndNeedsLogin() throws Exception {
        coach(aliceToken, "?source=friends").andExpect(status().isBadRequest());
        coach(aliceToken, "?period=7").andExpect(status().isBadRequest());
        mvc.perform(get("/api/coach")).andExpect(status().isUnauthorized());
    }

    @Test
    void practiceHandsAreListedAndShownWithNegativeIds() throws Exception {
        long older = insertPracticeHand(alice, clock.instant().minus(Duration.ofHours(2)));
        long newer = insertPracticeHand(alice, clock.instant().minus(Duration.ofHours(1)));

        mvc.perform(get("/api/hands?source=practice").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hands.length()").value(2))
                .andExpect(jsonPath("$.hands[0].id").value(-newer))
                .andExpect(jsonPath("$.hands[0].practice").value(true))
                .andExpect(jsonPath("$.hands[0].tableName").value("Practice"))
                .andExpect(jsonPath("$.hands[0].holeCards[0]").value("Qs"))
                .andExpect(jsonPath("$.hands[0].netResult").value(-60));
        mvc.perform(get("/api/hands").header("Authorization", "Bearer " + aliceToken))
                .andExpect(jsonPath("$.hands.length()").value(0));
        mvc.perform(get("/api/hands?source=bots").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isBadRequest());

        String body = mvc.perform(get("/api/hands/" + (-newer)).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.practice").value(true))
                .andExpect(jsonPath("$.olderId").value(-older))
                .andExpect(jsonPath("$.newerId").isEmpty())
                .andExpect(jsonPath("$.board.length()").value(5))
                .andExpect(jsonPath("$.players[0].you").value(true))
                .andExpect(jsonPath("$.players[0].name").value("alice"))
                .andExpect(jsonPath("$.players[1].name").value("Hard bot"))
                .andExpect(jsonPath("$.players[1].cards[0]").value("Ac"))
                .andExpect(jsonPath("$.players[2].name").value("Easy bot"))
                .andExpect(jsonPath("$.players[2].cards").isEmpty())
                .andExpect(jsonPath("$.actions.length()").value(14))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("8c", "8d");

        String bob = register("bob");
        mvc.perform(get("/api/hands/" + (-newer)).header("Authorization", "Bearer " + bob))
                .andExpect(status().isNotFound());
    }

    private long insertPracticeHand(UUID user, Instant at) {
        return jdbc.sql("""
                INSERT INTO practice_hand_history (user_id, played_at, big_blind, net_result, hand)
                VALUES (:u, :at, 10, -60, CAST(:hand AS jsonb)) RETURNING id""")
                .param("u", user).param("at", Timestamp.from(at)).param("hand", CALLING_STATION_HAND)
                .query(Long.class).single();
    }

    private ResultActions coach(String token, String query) throws Exception {
        return mvc.perform(get("/api/coach" + query).header("Authorization", "Bearer " + token));
    }

    /** Full two-step registration; returns the access token. */
    private String register(String username) throws Exception {
        String email = username + "@example.com";
        String started = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "email": "%s", "password": "correct-horse", "acceptTerms": true}""".formatted(username, email)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String body = mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s", "code": "%s"}""".formatted(
                        JsonPath.read(started, "$.registrationId"), emails.lastCodeFor(email))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }
}
