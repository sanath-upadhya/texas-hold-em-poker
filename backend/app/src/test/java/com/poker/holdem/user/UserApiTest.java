package com.poker.holdem.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.legal.LegalTerms;
import com.poker.holdem.support.ApiTestBase;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class UserApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager entityManager;

    @Test
    void newAccountGetsAPresetAvatar() throws Exception {
        String body = register("alice", "alice@example.com").andReturn().getResponse().getContentAsString();

        String avatar = JsonPath.read(body, "$.user.avatar");
        List<String> presets = Arrays.stream(Avatar.values()).map(Enum::name).toList();
        assertThat(presets).contains(avatar);
        assertThat(users.findByUsernameIgnoreCase("alice").orElseThrow().getAvatar().name()).isEqualTo(avatar);
    }

    @Test
    void meIncludesAvatarAndMemberSince() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void changesAvatar() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        updateAvatar(token, "\"OWL\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.avatar").value("OWL"));

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.avatar").value("OWL"));
        assertThat(users.findByUsernameIgnoreCase("alice").orElseThrow().getAvatar()).isEqualTo(Avatar.OWL);
    }

    @Test
    void unknownAvatarIsAFieldError() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        Avatar before = users.findByUsernameIgnoreCase("alice").orElseThrow().getAvatar();

        updateAvatar(token, "\"UNICORN\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.avatar").value("Unknown avatar"));
        // Keys are exact: lower case isn't accepted.
        updateAvatar(token, "\"owl\"").andExpect(status().isBadRequest());

        assertThat(users.findByUsernameIgnoreCase("alice").orElseThrow().getAvatar()).isEqualTo(before);
    }

    @Test
    void missingAvatarIsAFieldError() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        updateAvatar(token, "null")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.avatar").exists());
    }

    @Test
    void changingAvatarNeedsALogin() throws Exception {
        mvc.perform(put("/api/users/me/avatar").contentType(MediaType.APPLICATION_JSON).content("""
                {"avatar": "OWL"}"""))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changesPassword() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        changePassword(token, "correct-horse", "battery-staple").andExpect(status().isNoContent());

        login("alice", "battery-staple").andExpect(status().isOk());
        login("alice", "correct-horse").andExpect(status().isUnauthorized());
    }

    @Test
    void wrongCurrentPasswordIsAFieldErrorNotA401() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        changePassword(token, "wrong-password", "battery-staple")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currentPassword").value("Current password is incorrect"));

        login("alice", "correct-horse").andExpect(status().isOk());
    }

    @Test
    void newPasswordMustFollowTheRulesAndDiffer() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        changePassword(token, "correct-horse", "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());
        changePassword(token, "correct-horse", "correct-horse")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").value("Must be different from your current password"));
        // 25 characters but 75 bytes: over BCrypt's 72.
        changePassword(token, "correct-horse", "€".repeat(25))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());

        login("alice", "correct-horse").andExpect(status().isOk());
    }

    @Test
    void changingPasswordNeedsALogin() throws Exception {
        mvc.perform(put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON).content("""
                {"currentPassword": "correct-horse", "newPassword": "battery-staple"}"""))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions changePassword(String token, String current, String next) throws Exception {
        return mvc.perform(put("/api/users/me/password")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currentPassword": "%s", "newPassword": "%s"}""".formatted(current, next)));
    }

    private ResultActions login(String login, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"login": "%s", "password": "%s", "acceptTerms": true}""".formatted(login, password)));
    }

    private ResultActions updateAvatar(String token, String avatarJson) throws Exception {
        return mvc.perform(put("/api/users/me/avatar")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"avatar\": " + avatarJson + "}"));
    }

    /** Full two-step registration with the emailed code. */
    @Test
    void newAccountHasSeenNoTours() throws Exception {
        String body = register("alice", "alice@example.com").andReturn().getResponse().getContentAsString();

        List<String> seen = JsonPath.read(body, "$.user.toursSeen");
        assertThat(seen).isEmpty();
    }

    @Test
    void remembersEachTourOnce() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        long version = users.findByUsernameIgnoreCase("alice").orElseThrow().getVersion();

        tourSeen(token, "lobby").andExpect(status().isOk()).andExpect(jsonPath("$.toursSeen[0]").value("lobby"));
        tourSeen(token, "lobby").andExpect(status().isOk()).andExpect(jsonPath("$.toursSeen.length()").value(1));
        tourSeen(token, "table").andExpect(status().isOk());

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.toursSeen[0]").value("lobby"))
                .andExpect(jsonPath("$.toursSeen[1]").value("table"));
        // Leaves the version alone, so it can't clash with a chip balance change.
        assertThat(users.findByUsernameIgnoreCase("alice").orElseThrow().getVersion()).isEqualTo(version);
    }

    @Test
    void unknownTourIsNotFound() throws Exception {
        String token = token(register("alice", "alice@example.com"));

        tourSeen(token, "casino").andExpect(status().isNotFound());
        tourSeen(token, "LOBBY").andExpect(status().isNotFound());
        assertThat(users.findByUsernameIgnoreCase("alice").orElseThrow().getToursSeen()).isEmpty();
    }

    @Test
    void markingATourNeedsALogin() throws Exception {
        mvc.perform(put("/api/users/me/tours/lobby")).andExpect(status().isUnauthorized());
    }

    @Test
    void newAccountHasAcceptedTheCurrentTerms() throws Exception {
        String body = register("alice", "alice@example.com").andReturn().getResponse().getContentAsString();

        assertThat((Boolean) JsonPath.read(body, "$.user.termsAccepted")).isTrue();
        var alice = users.findByUsernameIgnoreCase("alice").orElseThrow();
        assertThat(alice.getTermsVersion()).isEqualTo(LegalTerms.VERSION);
        assertThat(alice.getTermsAcceptedAt()).isEqualTo(clock.instant());
    }

    @Test
    void accountFromBeforeTheTermsAcceptsThemOnce() throws Exception {
        String token = token(register("alice", "alice@example.com"));
        jdbc.update("update users set terms_version = null, terms_accepted_at = null where username = 'alice'");
        entityManager.clear();
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.termsAccepted").value(false));
        long version = users.findByUsernameIgnoreCase("alice").orElseThrow().getVersion();

        acceptTerms(token).andExpect(status().isOk()).andExpect(jsonPath("$.termsAccepted").value(true));
        var acceptedAt = users.findByUsernameIgnoreCase("alice").orElseThrow().getTermsAcceptedAt();
        clock.advance(java.time.Duration.ofMinutes(5));
        acceptTerms(token).andExpect(status().isOk()).andExpect(jsonPath("$.termsAccepted").value(true));

        var alice = users.findByUsernameIgnoreCase("alice").orElseThrow();
        assertThat(alice.getTermsVersion()).isEqualTo(LegalTerms.VERSION);
        assertThat(alice.getTermsAcceptedAt()).isEqualTo(acceptedAt);
        assertThat(alice.getVersion()).isEqualTo(version);
    }

    @Test
    void acceptingTermsNeedsALogin() throws Exception {
        mvc.perform(put("/api/users/me/terms")).andExpect(status().isUnauthorized());
    }

    private ResultActions acceptTerms(String token) throws Exception {
        return mvc.perform(put("/api/users/me/terms").header("Authorization", "Bearer " + token));
    }

    private ResultActions tourSeen(String token, String tour) throws Exception {
        return mvc.perform(put("/api/users/me/tours/" + tour).header("Authorization", "Bearer " + token));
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
