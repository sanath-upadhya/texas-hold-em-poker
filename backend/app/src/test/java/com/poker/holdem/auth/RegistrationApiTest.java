package com.poker.holdem.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import io.github.sanathupadhya.auth.signup.SignUps;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

class RegistrationApiTest extends ApiTestBase {

    private static final String EMAIL = "alice@example.com";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ChipTransactionRepository transactions;
    @Autowired SignUps signUps;
    @Autowired JdbcTemplate jdbc;

    // ------------------------------------------------------------- start

    @Test
    void registerEmailsACodeButCreatesNoAccountYet() throws Exception {
        start("alice", EMAIL)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.registrationId").isNotEmpty())
                .andExpect(jsonPath("$.email").value("a•••@example.com"))
                .andExpect(jsonPath("$.expiresInSeconds").value(600))
                .andExpect(jsonPath("$.resendInSeconds").value(60))
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        assertThat(emails.sent()).singleElement().satisfies(mail -> {
            assertThat(mail.to()).isEqualTo(EMAIL);
            assertThat(mail.code()).matches("\\d{6}");
            assertThat(mail.validFor()).isEqualTo(Duration.ofMinutes(10));
        });
        assertThat(users.existsByEmailIgnoreCase(EMAIL)).isFalse();
        assertThat(jdbc.queryForList("select code_hash from pending_registrations", String.class)).singleElement()
                .satisfies(hash -> assertThat(hash).doesNotContain(emails.lastCodeFor(EMAIL)));
    }

    @Test
    void termsMustBeAccepted() throws Exception {
        for (String accept : new String[] {"false", "null"}) {
            mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                    {"username": "alice", "email": "%s", "password": "correct-horse", "acceptTerms": %s}"""
                    .formatted(EMAIL, accept)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.acceptTerms").value(
                            "Please confirm you're 18 or older and agree to the Terms and Privacy policy"));
        }
        assertThat(emails.sent()).isEmpty();
        assertThat(pendingCount()).isZero();
    }

    @Test
    void alreadyRegisteredEmailIsRejectedImmediately() throws Exception {
        completeRegistration("alice", EMAIL);
        start("someone", "ALICE@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Email is already registered"));
    }

    @Test
    void registeringAgainWithTheSameEmailReplacesTheCode() throws Exception {
        String id = idOf(start("alice", EMAIL));
        String firstCode = emails.lastCodeFor(EMAIL);
        clock.advance(Duration.ofSeconds(61));

        String secondId = idOf(start("alice_2", EMAIL));
        assertThat(secondId).isEqualTo(id);
        verify(id, firstCode).andExpect(status().isBadRequest());
        verify(id, emails.lastCodeFor(EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.username").value("alice_2"));
    }

    @Test
    void failedEmailMeansNothingIsStored() throws Exception {
        emails.setFailing(true);
        start("alice", EMAIL)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("We couldn't send the verification email. Please try again."));
    }

    // ------------------------------------------------------------- verify

    @Test
    void rightCodeCreatesTheAccountWithChipsAndLogsIn() throws Exception {
        String id = idOf(start("alice", EMAIL));

        verify(id, emails.lastCodeFor(EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.username").value("alice"))
                .andExpect(jsonPath("$.user.chipBalance").value(50_000));

        var user = users.findByEmailIgnoreCase(EMAIL).orElseThrow();
        assertThat(transactions.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, 5)).getContent())
                .singleElement().satisfies(tx -> assertThat(tx.getType()).isEqualTo(ChipTransactionType.BONUS));
        assertThat(pendingCount()).isZero();
        // The registration is used up.
        verify(id, emails.lastCodeFor(EMAIL)).andExpect(status().isNotFound());
    }

    @Test
    void wrongCodeCountsDownAndFiveMistakesDiscardTheRegistration() throws Exception {
        String id = idOf(start("alice", EMAIL));
        String right = emails.lastCodeFor(EMAIL);
        String wrong = right.equals("000000") ? "111111" : "000000";

        for (int remaining = 4; remaining >= 1; remaining--) {
            verify(id, wrong)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Incorrect code."))
                    .andExpect(jsonPath("$.attemptsRemaining").value(remaining));
        }
        verify(id, wrong)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.attemptsRemaining").value(0))
                .andExpect(jsonPath("$.detail").value("Too many incorrect codes. Please register again."));

        // Even the right code no longer works, and no account was created.
        verify(id, right).andExpect(status().isNotFound());
        assertThat(users.existsByEmailIgnoreCase(EMAIL)).isFalse();
    }

    @Test
    void codeIsValidForExactlyTenMinutes() throws Exception {
        String id = idOf(start("alice", EMAIL));
        clock.advance(Duration.ofMinutes(9).plusSeconds(59));
        verify(id, emails.lastCodeFor(EMAIL)).andExpect(status().isCreated());
    }

    @Test
    void codeExpiresAtTenMinutes() throws Exception {
        String id = idOf(start("alice", EMAIL));
        clock.advance(Duration.ofMinutes(10));
        verify(id, emails.lastCodeFor(EMAIL))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.detail").value("This code has expired. Request a new one."));
        assertThat(users.existsByEmailIgnoreCase(EMAIL)).isFalse();
    }

    @Test
    void usernameTakenWhileWaitingIsAConflictAtVerify() throws Exception {
        String id = idOf(start("alice", EMAIL));
        completeRegistration("alice", "other@example.com");

        verify(id, emails.lastCodeFor(EMAIL))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("username"));
    }

    @Test
    void malformedCodeOrUnknownRegistration() throws Exception {
        String id = idOf(start("alice", EMAIL));
        verify(id, "12ab56")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").value("must be 6 digits"));
        verify(UUID.randomUUID().toString(), "123456").andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------- resend

    @Test
    void resendGivesAFreshTenMinutesAndInvalidatesTheOldCode() throws Exception {
        String id = idOf(start("alice", EMAIL));
        String oldCode = emails.lastCodeFor(EMAIL);

        clock.advance(Duration.ofMinutes(9));
        resend(id)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.registrationId").value(id))
                .andExpect(jsonPath("$.expiresInSeconds").value(600));
        String newCode = emails.lastCodeFor(EMAIL);
        assertThat(emails.sent()).hasSize(2);

        if (!newCode.equals(oldCode)) { // (1 in a million they match)
            verify(id, oldCode).andExpect(status().isBadRequest());
        }
        // 9:00 + 9:59 = 18:59 after registering: well past the first code's expiry, still valid.
        clock.advance(Duration.ofMinutes(9).plusSeconds(59));
        verify(id, newCode).andExpect(status().isCreated());
    }

    @Test
    void resendAlsoResetsTheWrongAttemptCount() throws Exception {
        String id = idOf(start("alice", EMAIL));
        String wrong = emails.lastCodeFor(EMAIL).equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 4; i++) {
            verify(id, wrong);
        }
        clock.advance(Duration.ofSeconds(60));
        resend(id).andExpect(status().isAccepted());
        verify(id, wrong).andExpect(jsonPath("$.attemptsRemaining").value(4));
    }

    @Test
    void resendWaitsSixtySeconds() throws Exception {
        String id = idOf(start("alice", EMAIL));
        clock.advance(Duration.ofSeconds(45));

        resend(id)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "15"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(15));
        clock.advance(Duration.ofSeconds(15));
        resend(id).andExpect(status().isAccepted());
    }

    @Test
    void atMostFiveCodesPerHourToOneAddress() throws Exception {
        String id = idOf(start("alice", EMAIL));
        for (int i = 0; i < 4; i++) {
            clock.advance(Duration.ofSeconds(60));
            resend(id).andExpect(status().isAccepted());
        }
        clock.advance(Duration.ofSeconds(60));
        resend(id)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Too many codes requested. Please try again later."));
        // Registering again with the same email counts too.
        start("alice", EMAIL).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofHours(1));
        resend(id).andExpect(status().isAccepted());
    }

    // ------------------------------------------------------------- housekeeping

    @Test
    void expiredRegistrationsAreCleanedUpAfterAnHour() throws Exception {
        start("alice", EMAIL);
        clock.advance(Duration.ofMinutes(10).plusMinutes(59));
        signUps.deleteExpired();
        assertThat(pendingCount()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(2));
        signUps.deleteExpired();
        assertThat(pendingCount()).isZero();
    }

    /**
     * Without the test transaction around it, like real requests: proves that wrong attempts are
     * committed even though the request fails, and that a failed email really stores nothing.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void attemptsPersistAcrossRequestsAndFailedEmailRollsBack() throws Exception {
        try {
            String id = idOf(start("alice", EMAIL));
            String wrong = emails.lastCodeFor(EMAIL).equals("000000") ? "111111" : "000000";
            verify(id, wrong).andExpect(jsonPath("$.attemptsRemaining").value(4));
            verify(id, wrong).andExpect(jsonPath("$.attemptsRemaining").value(3));
            assertThat(jdbc.queryForObject("select attempts from pending_registrations where id = ?", Integer.class,
                    UUID.fromString(id))).isEqualTo(2);

            emails.setFailing(true);
            start("bob", "bob@example.com").andExpect(status().isServiceUnavailable());
            assertThat(jdbc.queryForObject(
                    "select count(*) from pending_registrations where email = 'bob@example.com'", Integer.class))
                    .isZero();
        } finally {
            jdbc.update("delete from pending_registrations");
        }
    }

    // ------------------------------------------------------------- helpers

    private ResultActions start(String username, String email) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "email": "%s", "password": "correct-horse", "acceptTerms": true}""".formatted(username, email)));
    }

    private ResultActions verify(String id, String code) throws Exception {
        return mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s", "code": "%s"}""".formatted(id, code)));
    }

    private ResultActions resend(String id) throws Exception {
        return mvc.perform(post("/api/auth/register/resend").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s"}""".formatted(id)));
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.registrationId");
    }

    private void completeRegistration(String username, String email) throws Exception {
        String id = idOf(start(username, email));
        verify(id, emails.lastCodeFor(email)).andExpect(status().isCreated());
    }

    private int pendingCount() {
        return jdbc.queryForObject("select count(*) from pending_registrations", Integer.class);
    }
}
