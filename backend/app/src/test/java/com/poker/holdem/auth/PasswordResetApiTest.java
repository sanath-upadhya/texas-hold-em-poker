package com.poker.holdem.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.support.ApiTestBase;
import com.poker.holdem.support.RecordingEmailSender.Kind;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class PasswordResetApiTest extends ApiTestBase {

    private static final String EMAIL = "alice@example.com";

    @Autowired MockMvc mvc;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @BeforeEach
    void createAlice() throws Exception {
        String started = post("/api/auth/register", """
                {"username": "alice", "email": "%s", "password": "correct-horse", "acceptTerms": true}""".formatted(EMAIL))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        post("/api/auth/register/verify", """
                {"registrationId": "%s", "code": "%s"}""".formatted(
                JsonPath.read(started, "$.registrationId"), emails.lastCodeFor(EMAIL)))
                .andExpect(status().isCreated());
        emails.reset();
    }

    @Test
    void resetsThePasswordWithTheEmailedCodeAndLogsIn() throws Exception {
        String resetId = start("Alice@Example.com")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.email").value("a•••@example.com"))
                .andExpect(jsonPath("$.expiresInSeconds").value(600))
                .andExpect(jsonPath("$.resendInSeconds").value(60))
                .andReturn().getResponse().getContentAsString();
        assertThat(emails.sent()).singleElement().satisfies(mail -> {
            assertThat(mail.kind()).isEqualTo(Kind.PASSWORD_RESET);
            assertThat(mail.to()).isEqualTo(EMAIL);
            assertThat(mail.username()).isEqualTo("alice");
        });

        String token = JsonPath.read(confirm(id(resetId), emails.lastCodeFor(EMAIL), "battery-staple")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("alice"))
                .andReturn().getResponse().getContentAsString(), "$.accessToken");

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        login("battery-staple").andExpect(status().isOk());
        login("correct-horse").andExpect(status().isUnauthorized());
        // Used up.
        assertThat(jdbc.queryForObject("select count(*) from password_resets", Integer.class)).isZero();
        confirm(id(resetId), emails.lastCodeFor(EMAIL), "another-one").andExpect(status().isNotFound());
    }

    @Test
    void unknownEmailLooksTheSameButSendsNothingAndNoCodeWorks() throws Exception {
        String resetId = start("nobody@example.com")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.resetId").isNotEmpty())
                .andExpect(jsonPath("$.email").value("n•••@example.com"))
                .andExpect(jsonPath("$.expiresInSeconds").value(600))
                .andReturn().getResponse().getContentAsString();
        assertThat(emails.sent()).isEmpty();

        confirm(id(resetId), "123456", "battery-staple")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.attemptsRemaining").value(4));
        // Limits apply the same way.
        start("nobody@example.com").andExpect(status().isTooManyRequests());
    }

    @Test
    void wrongCodesCountDownThenDiscardTheRequest() throws Exception {
        String resetId = id(start(EMAIL).andReturn().getResponse().getContentAsString());
        String code = emails.lastCodeFor(EMAIL);
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int left = 4; left >= 1; left--) {
            confirm(resetId, wrong, "battery-staple")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Incorrect code."))
                    .andExpect(jsonPath("$.attemptsRemaining").value(left));
        }
        confirm(resetId, wrong, "battery-staple")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Too many incorrect codes. Please start again."))
                .andExpect(jsonPath("$.attemptsRemaining").value(0));

        confirm(resetId, code, "battery-staple").andExpect(status().isNotFound());
        login("correct-horse").andExpect(status().isOk());
    }

    @Test
    void codeExpiresAfterTenMinutesAndResendGivesANewOne() throws Exception {
        String resetId = id(start(EMAIL).andReturn().getResponse().getContentAsString());
        String first = emails.lastCodeFor(EMAIL);

        clock.advance(Duration.ofMinutes(10));
        confirm(resetId, first, "battery-staple").andExpect(status().isGone());

        resend(resetId).andExpect(status().isAccepted());
        assertThat(emails.sent()).hasSize(2);
        String second = emails.lastCodeFor(EMAIL);
        if (!second.equals(first)) {
            confirm(resetId, first, "battery-staple").andExpect(status().isBadRequest());
        }
        confirm(resetId, second, "battery-staple").andExpect(status().isOk());
    }

    @Test
    void resendAndRestartAreRateLimited() throws Exception {
        String resetId = id(start(EMAIL).andReturn().getResponse().getContentAsString());

        resend(resetId)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"));
        start(EMAIL).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofSeconds(60));
        // Asking again keeps the same request and sends a new code.
        String again = start(EMAIL).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        assertThat(id(again)).isEqualTo(resetId);
        assertThat(emails.sent()).hasSize(2);
    }

    @Test
    void newPasswordFollowsTheSignUpRules() throws Exception {
        String resetId = id(start(EMAIL).andReturn().getResponse().getContentAsString());
        String code = emails.lastCodeFor(EMAIL);

        confirm(resetId, code, "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());
        confirm(resetId, code, "€".repeat(25))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());
        start("not-an-email")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());

        // Neither counted as a wrong code.
        confirm(resetId, code, "battery-staple").andExpect(status().isOk());
    }

    @Test
    void unknownResetIdIsNotFound() throws Exception {
        confirm("00000000-0000-0000-0000-000000000000", "123456", "battery-staple")
                .andExpect(status().isNotFound());
        resend("00000000-0000-0000-0000-000000000000").andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions start(String email) throws Exception {
        return post("/api/auth/password-reset", """
                {"email": "%s"}""".formatted(email));
    }

    private ResultActions confirm(String resetId, String code, String newPassword) throws Exception {
        return post("/api/auth/password-reset/confirm", """
                {"resetId": "%s", "code": "%s", "newPassword": "%s"}""".formatted(resetId, code, newPassword));
    }

    private ResultActions resend(String resetId) throws Exception {
        return post("/api/auth/password-reset/resend", """
                {"resetId": "%s"}""".formatted(resetId));
    }

    private ResultActions login(String password) throws Exception {
        return post("/api/auth/login", """
                {"login": "alice", "password": "%s", "acceptTerms": true}""".formatted(password));
    }

    private ResultActions post(String path, String json) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(String body) {
        return JsonPath.read(body, "$.resetId");
    }
}
