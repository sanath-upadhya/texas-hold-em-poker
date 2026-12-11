package com.poker.holdem.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.support.ApiTestBase;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Roles: every account plays; staff paths need Analytics or Admin, read fresh on each request. */
class RolesApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    @Test
    void newAccountsArePlayers() throws Exception {
        ResultActions registered = register("alice", "alice@example.com")
                .andExpect(jsonPath("$.user.role").value("PLAYER"));
        String token = token(registered);

        me(token).andExpect(jsonPath("$.role").value("PLAYER"));
    }

    @Test
    void playersCantReachStaffPaths() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        mvc.perform(get("/api/analytics/summary").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void staffPathsNeedALogin() throws Exception {
        mvc.perform(get("/api/analytics/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void analyticsRoleAppliesWithoutLoggingInAgain() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        setRole("alice", Role.ANALYTICS);

        me(token).andExpect(jsonPath("$.role").value("ANALYTICS"));
        // Past the role check: no such endpoint yet.
        mvc.perform(get("/api/analytics/nothing-here").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/nothing-here").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminsHaveEverythingAnalyticsHas() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        setRole("alice", Role.ADMIN);

        me(token).andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(get("/api/analytics/nothing-here").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/nothing-here").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void takingTheRoleAwayAppliesOnTheNextRequest() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        setRole("alice", Role.ANALYTICS);
        mvc.perform(get("/api/analytics/nothing-here").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        setRole("alice", Role.PLAYER);

        mvc.perform(get("/api/analytics/nothing-here").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void savingTheProfileKeepsTheRole() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        setRole("alice", Role.ANALYTICS);

        mvc.perform(put("/api/users/me/avatar").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"avatar\": \"OWL\"}"))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE username = 'alice'", String.class))
                .isEqualTo("ANALYTICS");
    }

    private void setRole(String username, Role role) {
        // What scripts/set-role.sh does.
        jdbc.update("UPDATE users SET role = ? WHERE username = ?", role.name(), username);
        // Each request has its own persistence context in the app; the test shares one.
        entityManager.clear();
    }

    private ResultActions me(String token) throws Exception {
        return mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private ResultActions register(String username, String email) throws Exception {
        String started = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "email": "%s", "password": "correct-horse", "acceptTerms": true}""".formatted(username, email)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(started, "$.registrationId");
        return mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s", "code": "%s"}""".formatted(id, emails.lastCodeFor(email))))
                .andExpect(status().isCreated());
    }

    private static String token(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }
}
