package io.github.sanathupadhya.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.sanathupadhya.auth.limit.LocalFailureCounter;
import io.github.sanathupadhya.auth.limit.LoginLimiter;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

class LoginServiceTest {

    private static final String SECRET = "test-only-secret-that-is-at-least-32-bytes";

    private final AuthProperties props = new AuthProperties(SECRET, "test", null, "Locked, sorry.", null,
            new AuthProperties.LoginLimit(true, 3, 100, null, ""), null, null);
    private final TestAccounts accounts = new TestAccounts();
    private final List<LoginAttemptEvent> events = new ArrayList<>();
    private final SecretKeySpec key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private final LoginService logins = new LoginService(accounts, TestAccounts.ENCODER,
            new AccessTokens(new NimbusJwtEncoder(new ImmutableSecret<>(key)), props),
            new LoginLimiter(new LocalFailureCounter(Clock.systemUTC()), props.loginLimit()),
            e -> events.add((LoginAttemptEvent) e), props);

    @Test
    void signsInByUsernameOrEmailWithASignedToken() {
        SignedIn byName = logins.login(" Alice ", "correct-horse", "203.0.113.9");
        SignedIn byEmail = logins.login("ALICE@example.com", "correct-horse", "203.0.113.9");

        assertThat(byName.account().id()).isEqualTo("a1");
        assertThat(byEmail.account().id()).isEqualTo("a1");
        assertThat(byName.expiresIn()).isEqualTo(4 * 3600);
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("test"));
        Jwt jwt = decoder.decode(byName.accessToken());
        assertThat(jwt.getSubject()).isEqualTo("a1");
        assertThat(jwt.getClaimAsString("username")).isEqualTo("alice");
        assertThat(events).extracting(LoginAttemptEvent::outcome)
                .containsExactly(LoginOutcome.SUCCESS, LoginOutcome.SUCCESS);
    }

    @Test
    void wrongPasswordUnknownUserAndLongPasswordAnswerTheSame() {
        assertThatThrownBy(() -> logins.login("alice", "wrong", "203.0.113.9"))
                .isInstanceOf(InvalidCredentialsException.class).hasMessage("Invalid username or password");
        assertThatThrownBy(() -> logins.login("nobody", "correct-horse", "203.0.113.9"))
                .isInstanceOf(InvalidCredentialsException.class).hasMessage("Invalid username or password");
        String tooLong = "é".repeat(37); // 74 bytes
        assertThat(tooLong.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(LoginService.MAX_PASSWORD_BYTES);
        assertThatThrownBy(() -> logins.login("alice", tooLong, "203.0.113.9"))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(events).extracting(LoginAttemptEvent::outcome).containsExactly(
                LoginOutcome.WRONG_PASSWORD, LoginOutcome.UNKNOWN_USER, LoginOutcome.PASSWORD_TOO_LONG);
        assertThat(events.get(0).accountId()).isEqualTo("a1");
        assertThat(events.get(1).accountId()).isNull();
    }

    @Test
    void aLockedAccountWithTheRightPasswordGetsTheLockedMessage() {
        accounts.lock("a1");
        assertThatThrownBy(() -> logins.login("alice", "wrong", "203.0.113.9"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> logins.login("alice", "correct-horse", "203.0.113.9"))
                .isInstanceOf(AccountLockedException.class).hasMessage("Locked, sorry.");
        assertThat(events).extracting(LoginAttemptEvent::outcome).last().isEqualTo(LoginOutcome.LOCKED);
    }

    @Test
    void tooManyFailuresRefuseEvenTheRightPassword() {
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> logins.login("alice", "wrong", "203.0.113.9"))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
        assertThatThrownBy(() -> logins.login("alice@example.com", "correct-horse", "192.0.2.1"))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("Too many failed sign-in attempts");
        assertThat(events).extracting(LoginAttemptEvent::outcome).last().isEqualTo(LoginOutcome.RATE_LIMITED);
    }

    @Test
    void theRightPasswordClearsTheAccountsFailures() {
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> logins.login("alice", "wrong", "203.0.113.9"))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
        logins.login("alice", "correct-horse", "203.0.113.9");
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> logins.login("alice", "wrong", "203.0.113.9"))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
        assertThat(logins.login("alice", "correct-horse", "203.0.113.9").account().id()).isEqualTo("a1");
    }
}
