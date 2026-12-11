package com.poker.holdem.admin;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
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

class AdminConsoleApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    @Test
    void searchesUsernamesAndEmailsAndMasksEmails() throws Exception {
        String admin = admin();
        register("jamie", "jamie@example.com");
        register("bob", "bob@jazz.example");
        register("carol", "carol@example.com");

        mvc.perform(get("/api/admin/users").param("q", "JA").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.pageSize").value(AdminUsers.PAGE_SIZE))
                .andExpect(jsonPath("$.users[?(@.username == 'jamie')].email").value("j***@example.com"))
                .andExpect(jsonPath("$.users[?(@.username == 'bob')].chips").value(50_000))
                .andExpect(jsonPath("$.users[?(@.username == 'bob')].handsPlayed").value(0))
                .andExpect(jsonPath("$.users[?(@.username == 'bob')].playing").value(false));

        // Everyone when blank: alice the admin plus three.
        search(admin, "", "all").andExpect(jsonPath("$.total").value(4));
        // % and _ are plain letters, not wildcards.
        search(admin, "%", "all").andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void staffFilterAndDeletedAccountsLeftOut() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");
        String carol = token(register("carol", "carol@example.com"));
        changeRole(admin, "bob", "ANALYTICS", null).andExpect(status().isOk());
        deleteAccount(carol);

        search(admin, "", "staff")
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.users[*].username", org.hamcrest.Matchers.containsInAnyOrder("alice", "bob")));
        search(admin, "carol", "all").andExpect(jsonPath("$.total").value(0));
        search(admin, "", "banned").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.filter").value("Unknown filter"));
    }

    @Test
    void playerPageShowsFullEmailAndSelf() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");

        page(admin, "BOB")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"))
                .andExpect(jsonPath("$.email").value("bob@example.com"))
                .andExpect(jsonPath("$.role").value("PLAYER"))
                .andExpect(jsonPath("$.self").value(false))
                .andExpect(jsonPath("$.balance").value(50_000))
                .andExpect(jsonPath("$.atTables").value(0))
                .andExpect(jsonPath("$.seats.length()").value(0))
                .andExpect(jsonPath("$.handsPlayed").value(0))
                .andExpect(jsonPath("$.netWon").value(0))
                .andExpect(jsonPath("$.actions.length()").value(0));
        page(admin, "alice").andExpect(jsonPath("$.self").value(true));
        page(admin, "nobody").andExpect(status().isNotFound());
    }

    @Test
    void addsAndRemovesChipsWithTheReasonLogged() throws Exception {
        String admin = admin();
        String bob = token(register("bob", "bob@example.com"));

        adjust(admin, "bob", 5_000, "  Lost chips when the server restarted  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(55_000))
                .andExpect(jsonPath("$.chipHistory[0].type").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.chipHistory[0].amount").value(5_000))
                .andExpect(jsonPath("$.chipHistory[0].balanceAfter").value(55_000))
                .andExpect(jsonPath("$.chipHistory[0].note").value("Lost chips when the server restarted"))
                .andExpect(jsonPath("$.actions[0].action").value("CHIP_ADJUSTMENT"))
                .andExpect(jsonPath("$.actions[0].admin").value("alice"))
                .andExpect(jsonPath("$.actions[0].target").value("bob"))
                .andExpect(jsonPath("$.actions[0].amount").value(5_000));
        adjust(admin, "bob", -55_000, "Chip dumping").andExpect(jsonPath("$.balance").value(0));
        entityManager.clear();

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + bob))
                .andExpect(jsonPath("$.chipBalance").value(0));
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions.length()").value(2))
                .andExpect(jsonPath("$.actions[0].amount").value(-55_000))
                .andExpect(jsonPath("$.actions[0].reason").value("Chip dumping"))
                .andExpect(jsonPath("$.actions[1].amount").value(5_000))
                .andExpect(jsonPath("$.nextBefore").value(nullValue()));
    }

    @Test
    void refusesBadChipAdjustments() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");

        adjust(admin, "bob", 0, "x").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").value("Enter an amount other than zero"));
        adjust(admin, "bob", 1_000_001, "x").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").value("At most 1,000,000 chips at a time"));
        adjust(admin, "bob", -50_001, "x").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("bob has only 50,000 chips in their balance"));
        adjust(admin, "bob", 100, " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.reason").exists());
        adjust(admin, "alice", 100, "x").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("You can't adjust your own chips"));
        adjust(admin, "nobody", 100, "x").andExpect(status().isNotFound());

        page(admin, "bob").andExpect(jsonPath("$.balance").value(50_000))
                .andExpect(jsonPath("$.actions.length()").value(0));
    }

    @Test
    void roleChangesAreLoggedOncePerChange() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");

        changeRole(admin, "bob", "ANALYTICS", "Runs the numbers").andExpect(status().isOk());
        changeRole(admin, "bob", "ANALYTICS", null).andExpect(status().isOk());
        changeRole(admin, "bob", "PLAYER", " ").andExpect(status().isOk());

        mvc.perform(get("/api/admin/actions").param("size", "1").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions.length()").value(1))
                .andExpect(jsonPath("$.actions[0].fromRole").value("ANALYTICS"))
                .andExpect(jsonPath("$.actions[0].toRole").value("PLAYER"))
                .andExpect(jsonPath("$.actions[0].reason").value(nullValue()))
                .andExpect(jsonPath("$.nextBefore").isNumber());
        String first = mvc.perform(get("/api/admin/actions").param("size", "1")
                        .header("Authorization", "Bearer " + admin)).andReturn().getResponse().getContentAsString();
        Number before = JsonPath.read(first, "$.nextBefore");
        mvc.perform(get("/api/admin/actions").param("size", "1").param("before", before.toString())
                        .header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions[0].fromRole").value("PLAYER"))
                .andExpect(jsonPath("$.actions[0].toRole").value("ANALYTICS"))
                .andExpect(jsonPath("$.actions[0].reason").value("Runs the numbers"))
                .andExpect(jsonPath("$.nextBefore").value(nullValue()));
    }

    @Test
    void scriptChangesShowWithNoAdminAndDeletedAccountsAreNamedSo() throws Exception {
        String admin = admin();
        String bob = token(register("bob", "bob@example.com"));
        String bobId = jdbc.queryForObject("SELECT id::text FROM users WHERE username = 'bob'", String.class);
        // What scripts/set-role.sh writes.
        jdbc.update("""
                INSERT INTO admin_actions (admin_id, target_id, action, from_role, to_role, reason)
                VALUES (NULL, ?::uuid, 'ROLE_CHANGE', 'PLAYER', 'ANALYTICS', 'Set with scripts/set-role.sh')""", bobId);
        deleteAccount(bob);

        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions[0].admin").value(nullValue()))
                .andExpect(jsonPath("$.actions[0].target").value("Deleted player"));
    }

    @Test
    void logRowsCantBeChangedOrDeleted() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");
        adjust(admin, "bob", 10, "x").andExpect(status().isOk());

        assertThatThrownBy(() -> jdbc.update("UPDATE admin_actions SET amount = 1000000"))
                .hasMessageContaining("can't be changed or deleted");
    }

    @Test
    void onlyAdminsUseTheConsole() throws Exception {
        String bob = token(register("bob", "bob@example.com"));
        register("carol", "carol@example.com");
        jdbc.update("UPDATE users SET role = 'ANALYTICS' WHERE username = 'bob'");

        search(bob, "", "all").andExpect(status().isForbidden());
        page(bob, "carol").andExpect(status().isForbidden());
        adjust(bob, "carol", 10, "x").andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + bob))
                .andExpect(status().isForbidden());
    }

    @Test
    void lockedPlayersCantSignInOrUseTheirTokenUntilUnlocked() throws Exception {
        String admin = admin();
        String bob = token(register("bob", "bob@example.com"));

        send(admin, "/api/admin/users/bob/lock", "{\"reason\": \"Chip dumping\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.lockedAt").isNotEmpty())
                .andExpect(jsonPath("$.actions[0].action").value("LOCK"))
                .andExpect(jsonPath("$.actions[0].reason").value("Chip dumping"));
        entityManager.clear();

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + bob))
                .andExpect(status().isUnauthorized());
        login("bob", "correct-horse").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Account locked"));
        // A wrong password still gets the usual answer, so the lock isn't given away.
        login("bob", "wrong-password").andExpect(status().isUnauthorized());
        search(admin, "", "locked").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.users[0].status").value("LOCKED"));
        send(admin, "/api/admin/users/bob/lock", "{\"reason\": \"again\"}").andExpect(status().isConflict());

        send(admin, "/api/admin/users/bob/unlock", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.lockedAt").value(nullValue()))
                .andExpect(jsonPath("$.actions[0].action").value("UNLOCK"));
        entityManager.clear();
        login("bob", "correct-horse").andExpect(status().isOk());
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + bob)).andExpect(status().isOk());
        send(admin, "/api/admin/users/bob/unlock", "{}").andExpect(status().isConflict());
    }

    @Test
    void lockNeedsAReasonAndNeverYourOwnAccount() throws Exception {
        String admin = admin();
        register("bob", "bob@example.com");

        send(admin, "/api/admin/users/bob/lock", "{\"reason\": \" \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.reason").exists());
        send(admin, "/api/admin/users/alice/lock", "{\"reason\": \"x\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("You can't lock your own account"));
        send(admin, "/api/admin/users/alice/delete", "{\"reason\": \"x\", \"confirmUsername\": \"alice\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void adminsCanLockOtherAdmins() throws Exception {
        String admin = admin();
        String bob = token(register("bob", "bob@example.com"));
        changeRole(admin, "bob", "ADMIN", null).andExpect(status().isOk());

        send(admin, "/api/admin/users/bob/lock", "{\"reason\": \"Account taken over\"}").andExpect(status().isOk());
        entityManager.clear();
        search(bob, "", "all").andExpect(status().isUnauthorized());
    }

    @Test
    void deletesAnAccountOnceTheUsernameIsTypedAgain() throws Exception {
        String admin = admin();
        String bob = token(register("bob", "bob@example.com"));

        send(admin, "/api/admin/users/bob/delete", "{\"reason\": \"Asked by email\", \"confirmUsername\": \"bobby\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.confirmUsername").value("Type bob to confirm"));
        send(admin, "/api/admin/users/bob/delete", "{\"reason\": \"Asked by email\", \"confirmUsername\": \"BOB\"}")
                .andExpect(status().isNoContent());
        entityManager.clear();

        page(admin, "bob").andExpect(status().isNotFound());
        login("bob", "correct-horse").andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + bob))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/actions").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.actions[0].action").value("DELETE"))
                .andExpect(jsonPath("$.actions[0].target").value("Deleted player"))
                .andExpect(jsonPath("$.actions[0].reason").value("Asked by email"));
        // The username is free again.
        register("bob", "bob@example.com");
    }

    private ResultActions send(String token, String path, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String login, String password) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\": \"%s\", \"password\": \"%s\"}".formatted(login, password)));
    }

    /** alice, made admin the way scripts/set-role.sh does it. */
    private String admin() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = 'alice'");
        entityManager.clear();
        return token;
    }

    private ResultActions search(String token, String q, String filter) throws Exception {
        return mvc.perform(get("/api/admin/users").param("q", q).param("filter", filter)
                .header("Authorization", "Bearer " + token));
    }

    private ResultActions page(String token, String username) throws Exception {
        return mvc.perform(get("/api/admin/users/{u}", username).header("Authorization", "Bearer " + token));
    }

    private ResultActions adjust(String token, String username, long amount, String reason) throws Exception {
        return mvc.perform(post("/api/admin/users/{u}/chips", username).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %d, \"reason\": \"%s\"}".formatted(amount, reason)));
    }

    private ResultActions changeRole(String token, String login, String role, String reason) throws Exception {
        String body = reason == null ? "{\"role\": \"%s\"}".formatted(role)
                : "{\"role\": \"%s\", \"reason\": \"%s\"}".formatted(role, reason);
        return mvc.perform(put("/api/admin/users/{login}/role", login).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void deleteAccount(String token) throws Exception {
        mvc.perform(post("/api/users/me/delete")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"correct-horse\"}"))
                .andExpect(status().isNoContent());
        entityManager.clear();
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
