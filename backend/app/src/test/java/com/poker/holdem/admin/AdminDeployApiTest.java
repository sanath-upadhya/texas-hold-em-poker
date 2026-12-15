package com.poker.holdem.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.support.ApiTestBase;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AdminDeployApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    @BeforeEach
    void noDeploysYet() {
        jdbc.update("DELETE FROM deploys");
        jdbc.update("DELETE FROM deploy_changes");
        jdbc.update("DELETE FROM deploy_helper");
    }

    @Test
    void overviewShowsWhatsLiveTheNewestReleaseAndTheChangesBetween() throws Exception {
        // Postgres keeps microseconds and rounds the rest: start on a whole microsecond.
        clock.set(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        String admin = admin();
        helperSeen(Duration.ofSeconds(30), "sha-f8ef712", "sha-a91c3e0");
        jdbc.update("INSERT INTO deploy_changes (position, pr, title, migration) VALUES (0, 92, 'Deploy latest button', true)");
        jdbc.update("INSERT INTO deploy_changes (position, pr, title, migration) VALUES (1, NULL, 'A direct commit', false)");
        jdbc.update("""
                INSERT INTO deploys (version, status, requested_at, started_at, finished_at, step)
                VALUES ('sha-f8ef712', 'SUCCEEDED', ?, ?, ?, 7)""",
                ago(Duration.ofHours(3)), ago(Duration.ofHours(3)), ago(Duration.ofHours(2)));

        overview(admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.helper.online").value(true))
                .andExpect(jsonPath("$.live.version").value("sha-f8ef712"))
                .andExpect(jsonPath("$.live.title").value("Serve the app over HTTPS"))
                .andExpect(jsonPath("$.live.pr").value(89))
                .andExpect(jsonPath("$.live.deployedAt").value(clock.instant().minus(Duration.ofHours(2)).truncatedTo(java.time.temporal.ChronoUnit.MICROS).toString()))
                .andExpect(jsonPath("$.newest.version").value("sha-a91c3e0"))
                .andExpect(jsonPath("$.newest.pr").value(92))
                .andExpect(jsonPath("$.newest.changes", hasSize(2)))
                .andExpect(jsonPath("$.newest.changes[0].migration").value(true))
                .andExpect(jsonPath("$.newest.changes[1].pr").value(nullValue()))
                .andExpect(jsonPath("$.upToDate").value(false))
                .andExpect(jsonPath("$.current").value(nullValue()))
                .andExpect(jsonPath("$.recent[0].requestedBy").value(nullValue()))
                .andExpect(jsonPath("$.recent[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.steps", hasSize(7)));
    }

    @Test
    void deployLatestAddsARequestForTheHelperAndLogsIt() throws Exception {
        String admin = admin();
        helperSeen(Duration.ofSeconds(30), "sha-f8ef712", "sha-a91c3e0");

        deploy(admin, "{\"note\": \"  Email fix  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current.status").value("REQUESTED"))
                .andExpect(jsonPath("$.current.version").value("sha-a91c3e0"))
                .andExpect(jsonPath("$.current.requestedBy").value("alice"))
                .andExpect(jsonPath("$.current.note").value("Email fix"));
        Map<String, Object> row = jdbc.queryForMap("SELECT commit_sha, status FROM deploys");
        assertThat(row.get("commit_sha")).isEqualTo("a91c3e0" + "0".repeat(33));
        Map<String, Object> logged = jdbc.queryForMap("SELECT action, detail, reason FROM admin_actions");
        assertThat(logged).containsEntry("action", "DEPLOY").containsEntry("detail", "sha-a91c3e0")
                .containsEntry("reason", "Email fix");

        // One at a time.
        deploy(admin, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A deploy is already waiting or running"));
    }

    @Test
    void cancellingStopsAWaitingDeploy() throws Exception {
        String admin = admin();
        helperSeen(Duration.ofSeconds(30), "sha-f8ef712", "sha-a91c3e0");
        deploy(admin, null).andExpect(status().isOk());

        mvc.perform(post("/api/admin/deploy/cancel").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current").value(nullValue()))
                .andExpect(jsonPath("$.recent[0].status").value("CANCELLED"));
        assertThat(jdbc.queryForList("SELECT action FROM admin_actions ORDER BY id", String.class))
                .containsExactly("DEPLOY", "DEPLOY_CANCEL");

        // Once the helper has started it, it can't be cancelled.
        deploy(admin, null).andExpect(status().isOk());
        jdbc.update("UPDATE deploys SET status = 'RUNNING' WHERE status = 'REQUESTED'");
        mvc.perform(post("/api/admin/deploy/cancel").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
    }

    @Test
    void noDeployWhileTheHelperIsQuietOrTheSiteIsUpToDate() throws Exception {
        String admin = admin();
        deploy(admin, null).andExpect(status().isConflict());  // never checked in

        helperSeen(Duration.ofMinutes(4), "sha-f8ef712", "sha-a91c3e0");
        overview(admin).andExpect(jsonPath("$.helper.online").value(false));
        deploy(admin, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("The server's deploy helper")));

        helperSeen(Duration.ofSeconds(10), "sha-a91c3e0", "sha-a91c3e0");
        overview(admin).andExpect(jsonPath("$.upToDate").value(true));
        deploy(admin, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The live site already runs the newest release"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM deploys", Long.class)).isZero();
    }

    @Test
    void onlyAdminsSeeIt() throws Exception {
        String player = token(register("bob", "bob@example.com"));
        overview(player).andExpect(status().isForbidden());
        deploy(player, null).andExpect(status().isForbidden());
    }

    private void helperSeen(Duration ago, String live, String newest) {
        jdbc.update("DELETE FROM deploy_helper");
        jdbc.update("""
                INSERT INTO deploy_helper (id, seen_at, live_version, live_title, live_pr, newest_version,
                                           newest_commit, newest_title, newest_pr, newest_merged_at)
                VALUES (1, ?, ?, 'Serve the app over HTTPS', 89, ?, ?, 'Deploy latest button', 92, ?)""",
                ago(ago), live, newest, newest.substring(4) + "0".repeat(33), ago(Duration.ofMinutes(20)));
    }

    private Timestamp ago(Duration d) {
        return Timestamp.from(clock.instant().minus(d));
    }

    private ResultActions overview(String token) throws Exception {
        return mvc.perform(get("/api/admin/deploy").header("Authorization", "Bearer " + token));
    }

    private ResultActions deploy(String token, String body) throws Exception {
        var request = post("/api/admin/deploy").header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    /** alice, made admin the way scripts/set-role.sh does it. */
    private String admin() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = 'alice'");
        entityManager.clear();
        return token;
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
