package com.poker.holdem.admin;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.support.ApiTestBase;
import com.poker.holdem.table.bots.BotParam;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.model.BotModels;
import com.poker.holdem.table.bots.tuning.BotBrains;
import com.poker.holdem.table.bots.tuning.BotParamStore;
import com.poker.holdem.table.bots.tuning.BotSettings;
import com.poker.holdem.table.bots.tuning.BotTuner;
import com.poker.holdem.table.bots.tuning.NightlyTuning;
import com.poker.holdem.table.practice.BotDifficulty;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AdminBotsApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;
    @Autowired BotSettings settings;
    @Autowired BotParamStore store;
    @Autowired BotBrains brains;
    @Autowired NightlyTuning tuning;
    @Autowired AdminBots bots;
    @Autowired BotModels models;

    @AfterEach
    void forgetCaches() {
        tuning.runStartedRunsOn(null);
        bots.forgetWeek();
        settings.forget();
        for (BotDifficulty d : BotDifficulty.values()) {
            store.forget(d);
        }
    }

    @Test
    void overviewShowsEachDifficultysBrainAndWeekAgainstPeople() throws Exception {
        String admin = admin();
        jdbc.update("DELETE FROM bot_hands");
        hand("HARD", 20, 10);   // people won 2 big blinds
        hand("HARD", -10, 10);  // and lost 1
        hand("EASY", 50, 10);
        mixedHand();            // Mix em up tables count for no difficulty

        mvc.perform(get("/api/admin/bots").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelAvailable").value(false))
                .andExpect(jsonPath("$.difficulties[0].difficulty").value("EASY"))
                .andExpect(jsonPath("$.difficulties[0].brain").value("RULES"))
                .andExpect(jsonPath("$.difficulties[0].goal").value("people win 10 to 30 bb/100"))
                .andExpect(jsonPath("$.difficulties[0].handsThisWeek").value(1))
                .andExpect(jsonPath("$.difficulties[0].peopleBbPer100").value(500.0))
                .andExpect(jsonPath("$.difficulties[1].brain").value("TUNED"))
                .andExpect(jsonPath("$.difficulties[1].handsThisWeek").value(0))
                .andExpect(jsonPath("$.difficulties[1].peopleBbPer100").value(nullValue()))
                .andExpect(jsonPath("$.difficulties[2].handsThisWeek").value(2))
                .andExpect(jsonPath("$.difficulties[2].peopleBbPer100").value(50.0))
                .andExpect(jsonPath("$.difficulties[2].tunedVersion").value(0))
                .andExpect(jsonPath("$.tuning.enabled").value(true))
                .andExpect(jsonPath("$.tuning.paused").value(false))
                .andExpect(jsonPath("$.tuning.schedule").value("Every night at 4:00 AM UTC"));
    }

    @Test
    void switchingBrainsAppliesAtOnceAndIsLogged() throws Exception {
        String admin = admin();
        setBrains(admin, "[\"EASY\", \"MEDIUM\", \"HARD\"]", "RULES", "Tuning looks off")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.difficulties[0].brain").value("RULES"))
                .andExpect(jsonPath("$.difficulties[1].brain").value("RULES"))
                .andExpect(jsonPath("$.difficulties[2].brain").value("RULES"));
        org.assertj.core.api.Assertions.assertThat(brains.brain(BotDifficulty.HARD).name()).isEqualTo("RULES");

        // Easy was on Rules already: two lines, newest first.
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions.length()").value(2))
                .andExpect(jsonPath("$.actions[0].action").value("BOT_BRAIN"))
                .andExpect(jsonPath("$.actions[0].admin").value("alice"))
                .andExpect(jsonPath("$.actions[0].target").value(nullValue()))
                .andExpect(jsonPath("$.actions[0].detail").value("Hard bots: Tuned → Rules"))
                .andExpect(jsonPath("$.actions[0].reason").value("Tuning looks off"))
                .andExpect(jsonPath("$.actions[1].detail").value("Medium bots: Tuned → Rules"));

        jdbc.update("DELETE FROM bot_model_nodes");
        setBrains(admin, "[\"HARD\"]", "MODEL", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.brain").value("There's no trained model yet"));
        setBrains(admin, "[]", "TUNED", null).andExpect(status().isBadRequest());
    }

    @Test
    void modelCanBePickedOnceARunningServerHasOneLoaded() throws Exception {
        String admin = admin();
        jdbc.update("DELETE FROM bot_model_nodes");
        models.writeStatus(); // this server: no model
        mvc.perform(get("/api/admin/bots").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.modelAvailable").value(false))
                .andExpect(jsonPath("$.model").value(nullValue()))
                .andExpect(jsonPath("$.modelServers.length()").value(1))
                .andExpect(jsonPath("$.modelServers[0].modelVersion").value(nullValue()));

        Timestamp now = Timestamp.from(clock.instant());
        String info = """
                {"tag": "bot-model-v3", "version": 3, "publishedAt": "2026-12-02T10:00:00Z", "selfPlayHands": 6100000,
                 "headsUpBbPer100": 8.1, "sixHandedBbPer100": 5.4, "testHands": 200000}""";
        jdbc.update("""
                INSERT INTO bot_model_nodes (node_id, model_tag, loaded_at, info, fallbacks_24h, updated_at)
                VALUES ('backend-9', 'bot-model-v3', ?, CAST(? AS jsonb), 12, ?)""", now, info, now);
        // A server that stopped writing (not running) is left out.
        jdbc.update("""
                INSERT INTO bot_model_nodes (node_id, model_tag, info, error, error_at, fallbacks_24h, updated_at)
                VALUES ('backend-old', NULL, NULL, 'gone', ?, 5, ?)""", now,
                Timestamp.from(clock.instant().minus(java.time.Duration.ofMinutes(10))));

        setBrains(admin, "[\"HARD\"]", "MODEL", "Model passed its tests").andExpect(status().isOk())
                .andExpect(jsonPath("$.modelAvailable").value(true))
                .andExpect(jsonPath("$.difficulties[2].brain").value("MODEL"))
                .andExpect(jsonPath("$.model.version").value(3))
                .andExpect(jsonPath("$.model.publishedAt").value("2026-12-02T10:00:00Z"))
                .andExpect(jsonPath("$.model.selfPlayHands").value(6100000))
                .andExpect(jsonPath("$.model.headsUpBbPer100").value(8.1))
                .andExpect(jsonPath("$.model.testHands").value(200000))
                .andExpect(jsonPath("$.model.fallbacks24h").value(12))
                .andExpect(jsonPath("$.modelServers.length()").value(2))
                .andExpect(jsonPath("$.modelServers[0].node").value("backend-9"))
                .andExpect(jsonPath("$.modelServers[0].modelVersion").value(3))
                .andExpect(jsonPath("$.modelServers[1].modelVersion").value(nullValue()));
        org.assertj.core.api.Assertions.assertThat(brains.brain(BotDifficulty.HARD).name()).isEqualTo("MODEL");
        // Model brain: the rules bot underneath reads the Tuned numbers.
        org.assertj.core.api.Assertions.assertThat(brains.paramsFor(BotDifficulty.HARD).version())
                .isEqualTo(store.latestOrRules(BotDifficulty.HARD).version());
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions[0].detail").value("Hard bots: Tuned → Model"));
    }

    @Test
    void tuningCanBePausedAndResumed() throws Exception {
        String admin = admin();
        pause(admin, true).andExpect(status().isOk()).andExpect(jsonPath("$.tuning.paused").value(true));
        pause(admin, true).andExpect(status().isOk());
        pause(admin, false).andExpect(jsonPath("$.tuning.paused").value(false));
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions.length()").value(2))
                .andExpect(jsonPath("$.actions[0].action").value("BOT_TUNING_RESUME"))
                .andExpect(jsonPath("$.actions[1].action").value("BOT_TUNING_PAUSE"));
    }

    @Test
    void tuningCanBeRunNowOnceAtATimeAndIsLogged() throws Exception {
        String admin = admin();
        java.util.List<Runnable> started = new java.util.ArrayList<>();
        tuning.runStartedRunsOn(started::add);

        runNow(admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.tuning.runningSince").isNotEmpty());
        runNow(admin).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A tuning run is already going"));
        org.assertj.core.api.Assertions.assertThat(started).hasSize(1);
        mvc.perform(get("/api/admin/bots").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.tuning.runningSince").isNotEmpty());
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions.length()").value(1))
                .andExpect(jsonPath("$.actions[0].action").value("BOT_TUNING_RUN"))
                .andExpect(jsonPath("$.actions[0].target").value(nullValue()));
    }

    @Test
    void aPausedTuningCantBeRunNow() throws Exception {
        String admin = admin();
        tuning.runStartedRunsOn(r -> {});
        pause(admin, true);
        runNow(admin).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Tuning is paused. Resume it to run it now"));
        mvc.perform(get("/api/admin/bots").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.tuning.runningSince").value(nullValue()));
    }

    @Test
    void onlyAdminsCanRunTuning() throws Exception {
        tuning.runStartedRunsOn(r -> {});
        runNow(token(register("bob", "bob@example.com"))).andExpect(status().isForbidden());
    }

    private ResultActions runNow(String token) throws Exception {
        return mvc.perform(post("/api/admin/bots/tuning/run").header("Authorization", "Bearer " + token));
    }

    @Test
    void historyListsVersionsAndRollbackMakesANewOne() throws Exception {
        String admin = admin();
        BotParams v1 = BotParams.medium().with(BotParam.BLUFF_RATE, 0.088);
        store.save(BotDifficulty.MEDIUM, v1, "TUNING",
                List.of(new BotTuner.Change(BotParam.BLUFF_RATE, 0.08, 0.088)), 640, "Bots +1.2 bb/100", null, null,
                null);
        store.save(BotDifficulty.MEDIUM, v1.with(BotParam.OPEN_AT, 0.9), "TUNING",
                List.of(new BotTuner.Change(BotParam.OPEN_AT, 0.95, 0.9)), 700, "Bots +0.8 bb/100", null, null, null);

        history(admin, "MEDIUM")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latestVersion").value(2))
                .andExpect(jsonPath("$.versions.length()").value(3))
                .andExpect(jsonPath("$.versions[0].version").value(2))
                .andExpect(jsonPath("$.versions[0].latest").value(true))
                .andExpect(jsonPath("$.versions[0].changes[0].param").value("OPEN_AT"))
                .andExpect(jsonPath("$.versions[0].changes[0].description")
                        .value(BotParam.OPEN_AT.description()))
                .andExpect(jsonPath("$.versions[1].handsUsed").value(640))
                .andExpect(jsonPath("$.versions[2].version").value(0))
                .andExpect(jsonPath("$.versions[2].source").value("RULES"));

        rollback(admin, "MEDIUM", 1, "v2 opens too much")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latestVersion").value(3))
                .andExpect(jsonPath("$.versions[0].source").value("ROLLBACK"))
                .andExpect(jsonPath("$.versions[0].rolledBackTo").value(1))
                .andExpect(jsonPath("$.versions[0].createdBy").value("alice"))
                .andExpect(jsonPath("$.versions[0].note").value("v2 opens too much"))
                .andExpect(jsonPath("$.versions[0].changes[0].from").value(0.9))
                .andExpect(jsonPath("$.versions[0].changes[0].to").value(0.95));
        org.assertj.core.api.Assertions.assertThat(brains.paramsFor(BotDifficulty.MEDIUM).get(BotParam.OPEN_AT))
                .isEqualTo(0.95);

        rollback(admin, "MEDIUM", 1, null).andExpect(status().isConflict());
        rollback(admin, "MEDIUM", 9, null).andExpect(status().isNotFound());
        rollback(admin, "MEDIUM", 0, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.versions[0].changes[0].param").value("BLUFF_RATE"));
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions[0].detail").value("Medium bots back to v0's numbers (now v4)"))
                .andExpect(jsonPath("$.actions[1].detail").value("Medium bots back to v1's numbers (now v3)"));
    }

    @Test
    void onlyAdminsReachTheBotsTab() throws Exception {
        admin();
        String bob = token(register("bob", "bob@example.com"));
        mvc.perform(get("/api/admin/bots").header("Authorization", "Bearer " + bob))
                .andExpect(status().isForbidden());
    }

    private void hand(String difficulty, long humanNet, long bigBlind) {
        jdbc.update("""
                INSERT INTO bot_hands (played_at, big_blind, players, human_net, hand)
                VALUES (?, ?, 2, ?, CAST(? AS jsonb))""", Timestamp.from(clock.instant()), bigBlind, humanNet, """
                {"seats":[{"seat":0,"human":true},{"seat":1,"human":false,"difficulty":"%s"}]}""".formatted(difficulty));
    }

    private void mixedHand() {
        jdbc.update("""
                INSERT INTO bot_hands (played_at, big_blind, players, human_net, hand)
                VALUES (?, 10, 3, 30, CAST(? AS jsonb))""", Timestamp.from(clock.instant()), """
                {"seats":[{"seat":0,"human":true},{"seat":1,"human":false,"difficulty":"EASY"},
                 {"seat":2,"human":false,"difficulty":"HARD"}]}""");
    }

    private ResultActions setBrains(String token, String difficulties, String brain, String reason)
            throws Exception {
        String body = "{\"difficulties\": %s, \"brain\": \"%s\"%s}".formatted(difficulties, brain,
                reason == null ? "" : ", \"reason\": \"" + reason + "\"");
        return mvc.perform(put("/api/admin/bots/brains").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions pause(String token, boolean paused) throws Exception {
        return mvc.perform(put("/api/admin/bots/tuning").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"paused\": " + paused + "}"));
    }

    private ResultActions history(String token, String difficulty) throws Exception {
        return mvc.perform(get("/api/admin/bots/{d}/history", difficulty).header("Authorization", "Bearer " + token));
    }

    private ResultActions rollback(String token, String difficulty, int version, String reason) throws Exception {
        String body = reason == null ? "{\"version\": %d}".formatted(version)
                : "{\"version\": %d, \"reason\": \"%s\"}".formatted(version, reason);
        return mvc.perform(post("/api/admin/bots/{d}/rollback", difficulty).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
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
