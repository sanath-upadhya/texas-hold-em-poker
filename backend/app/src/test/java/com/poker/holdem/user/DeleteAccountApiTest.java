package com.poker.holdem.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class DeleteAccountApiTest extends ApiTestBase {

    private static final String EMAIL = "alice@example.com";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;

    @Test
    void deletesAndAnonymisesTheAccountAndRefusesItsTokens() throws Exception {
        String token = register("alice", EMAIL);
        UUID id = users.findByUsernameIgnoreCase("alice").orElseThrow().getId();

        delete(token, "correct-horse").andExpect(status().isNoContent());

        UserEntity deleted = users.findById(id).orElseThrow();
        assertThat(deleted.getDeletedAt()).isNotNull();
        assertThat(deleted.getUsername()).startsWith("deleted-").doesNotContain("alice");
        assertThat(deleted.getEmail()).doesNotContain("alice").endsWith("@deleted.invalid");
        assertThat(deleted.getChipBalance()).isZero();
        // The token issued before the deletion no longer works.
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        login("alice", "correct-horse").andExpect(status().isUnauthorized());
        login(EMAIL, "correct-horse").andExpect(status().isUnauthorized());
    }

    @Test
    void theSameUsernameAndEmailCanSignUpAgainAsANewPlayer() throws Exception {
        delete(register("alice", EMAIL), "correct-horse").andExpect(status().isNoContent());

        String again = register("alice", EMAIL);

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + again))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.chipBalance").value(50_000));
    }

    @Test
    void wrongPasswordIsAFieldErrorAndDeletesNothing() throws Exception {
        String token = register("alice", EMAIL);

        delete(token, "wrong-password")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").value("Password is incorrect"));
        delete(token, "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());

        assertThat(users.findByUsernameIgnoreCase("alice").orElseThrow().getDeletedAt()).isNull();
        login("alice", "correct-horse").andExpect(status().isOk());
    }

    @Test
    void refusedWhileSeatedAtATable() throws Exception {
        String token = register("alice", EMAIL);
        UUID id = users.findByUsernameIgnoreCase("alice").orElseThrow().getId();
        Long table = jdbc.queryForObject("SELECT id FROM poker_tables ORDER BY id LIMIT 1", Long.class);
        jdbc.update("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (?, 0, ?, 100)",
                table, id);

        delete(token, "correct-horse")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("seat"))
                .andExpect(jsonPath("$.detail").value("Leave your table first, then delete your account."));

        assertThat(users.findById(id).orElseThrow().getDeletedAt()).isNull();
    }

    @Test
    void aPendingPasswordResetStopsWorking() throws Exception {
        String token = register("alice", EMAIL);
        String started = mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"" + EMAIL + "\"}"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String code = emails.lastCodeFor(EMAIL);

        delete(token, "correct-horse").andExpect(status().isNoContent());

        mvc.perform(post("/api/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resetId": "%s", "code": "%s", "newPassword": "battery-staple"}"""
                                .formatted(JsonPath.read(started, "$.resetId"), code)))
                .andExpect(status().isNotFound());
    }

    @Test
    void needsALogin() throws Exception {
        mvc.perform(post("/api/users/me/delete").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"correct-horse\"}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions delete(String token, String password) throws Exception {
        return mvc.perform(post("/api/users/me/delete")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\": \"" + password + "\"}"));
    }

    private ResultActions login(String login, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\": \"" + login + "\", \"password\": \"" + password + "\"}"));
    }

    /** Full two-step registration; returns the access token. */
    private String register(String username, String email) throws Exception {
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
