package com.poker.holdem.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.config.SecurityConfig;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AuthApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ChipTransactionRepository transactions;
    @Autowired JwtEncoder jwtEncoder;

    // ---------------------------------------------------------------- register

    @Test
    void registerCreatesUserWithBonusAndReturnsToken() throws Exception {
        register("alice", "Alice@Example.com", "correct-horse")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(4 * 60 * 60))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.username").value("alice"))
                .andExpect(jsonPath("$.user.email").value("alice@example.com"))
                .andExpect(jsonPath("$.user.chipBalance").value(50_000))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());

        UserEntity user = users.findByUsernameIgnoreCase("alice").orElseThrow();
        assertThat(user.getPasswordHash()).startsWith("{bcrypt}").doesNotContain("correct-horse");
        var txs = transactions.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, 10));
        assertThat(txs.getContent()).singleElement().satisfies(tx -> {
            assertThat(tx.getType()).isEqualTo(ChipTransactionType.BONUS);
            assertThat(tx.getAmount()).isEqualTo(50_000);
            assertThat(tx.getBalanceAfter()).isEqualTo(50_000);
        });
    }

    @Test
    void duplicateUsernameIgnoringCaseIsConflict() throws Exception {
        register("alice", "alice@example.com", "correct-horse").andExpect(status().isCreated());
        register("ALICE", "other@example.com", "correct-horse")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("username"));
    }

    @Test
    void duplicateEmailIgnoringCaseIsConflict() throws Exception {
        register("alice", "alice@example.com", "correct-horse").andExpect(status().isCreated());
        register("alice2", "ALICE@example.com", "correct-horse")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("email"));
    }

    @Test
    void invalidFieldsAreReportedPerField() throws Exception {
        startRegistration("a!", "not-an-email", "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.username").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void passwordOver72BytesIsRejected() throws Exception {
        // 40 characters but 80 bytes in UTF-8.
        startRegistration("alice", "alice@example.com", "é".repeat(40))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- login

    @Test
    void loginWithUsernameOrEmailIgnoringCase() throws Exception {
        register("alice", "alice@example.com", "correct-horse").andExpect(status().isCreated());

        login("Alice", "correct-horse")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.username").value("alice"));
        login("ALICE@example.com", "correct-horse").andExpect(status().isOk());
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameError() throws Exception {
        register("alice", "alice@example.com", "correct-horse").andExpect(status().isCreated());

        String wrongPassword = login("alice", "wrong-password")
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownUser = login("nobody", "correct-horse")
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(wrongPassword, "$.detail"))
                .isEqualTo(JsonPath.<String>read(unknownUser, "$.detail"))
                .isEqualTo("Invalid username or password");
    }

    @Test
    void blankLoginFieldsAreBadRequest() throws Exception {
        login("", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.login").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    // ---------------------------------------------------------------- /me

    @Test
    void meReturnsCurrentUserWithValidToken() throws Exception {
        String token = tokenFrom(register("alice", "alice@example.com", "correct-horse"));

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.chipBalance").value(50_000));
    }

    @Test
    void meWithoutTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedTokenIsUnauthorized() throws Exception {
        String token = tokenFrom(register("alice", "alice@example.com", "correct-horse"));
        String[] parts = token.split("\\.");
        // Flip one character of the payload: the signature no longer matches.
        char c = parts[1].charAt(5);
        parts[1] = parts[1].substring(0, 5) + (c == 'A' ? 'B' : 'A') + parts[1].substring(6);

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + String.join(".", parts)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsUnauthorized() throws Exception {
        String token = tokenFrom(register("alice", "alice@example.com", "correct-horse"));
        String subject = JsonPath.read(
                new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1])), "$.sub");

        Instant past = Instant.now().minus(5, ChronoUnit.HOURS);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.TOKEN_ISSUER)
                .subject(subject)
                .issuedAt(past)
                .expiresAt(past.plus(1, ChronoUnit.HOURS))
                .build();
        String expired = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    /** Step 1 only: emails a code. */
    private ResultActions startRegistration(String username, String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "email": "%s", "password": "%s", "acceptTerms": true}""".formatted(username, email, password)));
    }

    /** Full registration: start, then verify with the emailed code. Returns the verify result. */
    private ResultActions register(String username, String email, String password) throws Exception {
        ResultActions started = startRegistration(username, email, password);
        if (started.andReturn().getResponse().getStatus() != 202) {
            return started;
        }
        String id = JsonPath.read(started.andReturn().getResponse().getContentAsString(), "$.registrationId");
        String code = emails.lastCodeFor(email);
        return mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s", "code": "%s"}""".formatted(id, code)));
    }

    private ResultActions login(String login, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"login": "%s", "password": "%s", "acceptTerms": true}""".formatted(login, password)));
    }

    private static String tokenFrom(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }
}
