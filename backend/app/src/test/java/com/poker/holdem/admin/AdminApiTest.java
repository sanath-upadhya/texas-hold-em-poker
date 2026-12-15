package com.poker.holdem.admin;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.support.ApiTestBase;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AdminApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    @Test
    void adminGivesTheAnalyticsRoleByUsername() throws Exception {
        String admin = admin();
        String bob = token(register("bob", "bob@example.com"));

        changeRole(admin, "BOB", "ANALYTICS")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"))
                .andExpect(jsonPath("$.role").value("ANALYTICS"))
                .andExpect(jsonPath("$.previousRole").value("PLAYER"));
        entityManager.clear();

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + bob))
                .andExpect(jsonPath("$.role").value("ANALYTICS"));
        // Analytics isn't admin.
        mvc.perform(get("/api/admin/staff").header("Authorization", "Bearer " + bob))
                .andExpect(status().isForbidden());
    }

    @Test
    void findsTheAccountByEmailToo() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");

        changeRole(admin, "Bob@Example.com", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void listsTheStaffAdminsFirst() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");
        register("carol", "carol@example.com");
        register("dave", "dave@example.com");
        changeRole(admin, "carol", "ANALYTICS").andExpect(status().isOk());
        changeRole(admin, "bob", "ANALYTICS").andExpect(status().isOk());

        mvc.perform(get("/api/admin/staff").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].username").value("alice"))
                .andExpect(jsonPath("$[0].role").value("ADMIN"))
                .andExpect(jsonPath("$[1].username").value("bob"))
                .andExpect(jsonPath("$[2].username").value("carol"));
    }

    @Test
    void cantChangeYourOwnRole() throws Exception {
        String admin = admin();

        changeRole(admin, "alice", "PLAYER")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("You can't change your own role"));
    }

    @Test
    void unknownAccountIs404() throws Exception {
        changeRole(admin(), "nobody", "ANALYTICS").andExpect(status().isNotFound());
    }

    @Test
    void unknownRoleIsAFieldError() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");

        changeRole(admin, "bob", "OWNER")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.role").value("Unknown role"));
    }

    @Test
    void playersAndAnalyticsCantChangeRoles() throws Exception {
        String bob = token(register("bob", "bob@example.com"));
        register("carol", "carol@example.com");

        changeRole(bob, "carol", "ADMIN").andExpect(status().isForbidden());

        jdbc.update("UPDATE users SET role = 'ANALYTICS' WHERE username = 'bob'");
        changeRole(bob, "carol", "ADMIN").andExpect(status().isForbidden());
    }

    /** alice, made admin the way scripts/set-role.sh does it. */
    private String admin() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = 'alice'");
        entityManager.clear();
        return token;
    }

    private ResultActions changeRole(String token, String login, String role) throws Exception {
        return mvc.perform(put("/api/admin/users/{login}/role", login).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"%s\"}".formatted(role)));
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
