package com.poker.holdem.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class TopUpApiTest extends ApiTestBase {

    private static final String EMAIL = "alice@example.com";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    @Test
    void notAvailableWithPlentyOfChips() throws Exception {
        String token = register();

        topUpStatus(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.amount").value(0))
                .andExpect(jsonPath("$.totalChips").value(50_000))
                .andExpect(jsonPath("$.threshold").value(1_000))
                .andExpect(jsonPath("$.topUpTo").value(10_000))
                .andExpect(jsonPath("$.nextTopUpAt").isEmpty());
        topUp(token)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("topUp"));
    }

    @Test
    void topsUpToTenThousandThenOnceADay() throws Exception {
        String token = register();
        UUID id = setBalance(300);

        topUpStatus(token)
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.amount").value(9_700));
        topUp(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chipBalance").value(10_000));
        assertThat(jdbc.queryForObject(
                "SELECT amount FROM chip_transactions WHERE user_id = ? AND type = 'TOP_UP'", Long.class, id))
                .isEqualTo(9_700);

        // Lose it all again: still on the cooldown, which runs for a day from the top-up.
        setBalance(0);
        Instant expected = clock.instant().plus(Duration.ofHours(24));
        String body = topUpStatus(token)
                .andExpect(jsonPath("$.available").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(Instant.parse(JsonPath.read(body, "$.nextTopUpAt"))).isCloseTo(expected, within(1, ChronoUnit.MILLIS));
        topUp(token).andExpect(status().isConflict());

        clock.advance(Duration.ofHours(23).plusMinutes(59));
        topUp(token).andExpect(status().isConflict());

        clock.advance(Duration.ofMinutes(1).plusMillis(1)); // (Postgres rounds to microseconds)
        topUpStatus(token)
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.amount").value(10_000))
                .andExpect(jsonPath("$.nextTopUpAt").isEmpty());
        topUp(token).andExpect(jsonPath("$.chipBalance").value(10_000));
    }

    @Test
    void chipsAtATableCount() throws Exception {
        String token = register();
        UUID id = setBalance(100);
        Long table = jdbc.queryForObject("SELECT id FROM poker_tables ORDER BY id LIMIT 1", Long.class);
        jdbc.update("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (?, 0, ?, 5000)",
                table, id);

        topUpStatus(token)
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.totalChips").value(5_100));
        topUp(token).andExpect(status().isConflict());

        jdbc.update("UPDATE table_seats SET stack = 400 WHERE user_id = ?", id);
        topUpStatus(token).andExpect(jsonPath("$.amount").value(9_500));
        topUp(token).andExpect(jsonPath("$.chipBalance").value(9_600));
    }

    @Test
    void needsALogin() throws Exception {
        mvc.perform(get("/api/users/me/top-up")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/users/me/top-up")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private UUID setBalance(long chips) {
        // The test shares one transaction with the requests: drop cached entities so they see this.
        entityManager.flush();
        entityManager.clear();
        UUID id = users.findByUsernameIgnoreCase("alice").orElseThrow().getId();
        jdbc.update("UPDATE users SET chip_balance = ? WHERE id = ?", chips, id);
        entityManager.clear();
        return id;
    }

    private ResultActions topUpStatus(String token) throws Exception {
        return mvc.perform(get("/api/users/me/top-up").header("Authorization", "Bearer " + token));
    }

    private ResultActions topUp(String token) throws Exception {
        return mvc.perform(post("/api/users/me/top-up").header("Authorization", "Bearer " + token));
    }

    /** Full two-step registration as alice; returns the access token. */
    private String register() throws Exception {
        String started = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "alice", "email": "%s", "password": "correct-horse", "acceptTerms": true}""".formatted(EMAIL)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String body = mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s", "code": "%s"}""".formatted(
                        JsonPath.read(started, "$.registrationId"), emails.lastCodeFor(EMAIL))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }
}
