package io.github.sanathupadhya.auth.limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginLimiterTest {

    private static final AuthProperties.LoginLimit PROPS =
            new AuthProperties.LoginLimit(true, 3, 5, Duration.ofMinutes(15), "");

    @Test
    void refusesAfterTheAccountsFailuresUntilTheWindowEnds() {
        MovingClock clock = new MovingClock();
        LoginLimiter limiter = new LoginLimiter(new LocalFailureCounter(clock), PROPS);
        for (int i = 0; i < 3; i++) {
            limiter.check("account:a", "alice", "203.0.113." + i);
            limiter.recordFailure("account:a", "203.0.113." + i);
        }
        assertThatThrownBy(() -> limiter.check("account:a", "alice", "192.0.2.1"))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(15 * 60));
        clock.now = clock.now.plus(Duration.ofMinutes(15));
        assertThatNoException().isThrownBy(() -> limiter.check("account:a", "alice", "192.0.2.1"));
    }

    @Test
    void refusesAnAddressAfterItsFailuresWhateverTheAccount() {
        LoginLimiter limiter = new LoginLimiter(new LocalFailureCounter(new MovingClock()), PROPS);
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("login:user" + i, "203.0.113.9");
        }
        assertThatThrownBy(() -> limiter.check("login:someone-else", "someone-else", "203.0.113.9"))
                .isInstanceOf(TooManyRequestsException.class);
        assertThatNoException().isThrownBy(() -> limiter.check("login:someone-else", "someone-else", "192.0.2.1"));
    }

    @Test
    void successClearsTheAccountNotTheAddress() {
        LoginLimiter limiter = new LoginLimiter(new LocalFailureCounter(new MovingClock()), PROPS);
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("account:a", "203.0.113.9");
        }
        limiter.recordSuccess("account:a");
        assertThatNoException().isThrownBy(() -> limiter.check("account:a", "alice", "192.0.2.1"));
    }

    @Test
    void turnedOffNeverRefuses() {
        LoginLimiter limiter = new LoginLimiter(new LocalFailureCounter(new MovingClock()),
                new AuthProperties.LoginLimit(false, 1, 1, Duration.ofMinutes(1), ""));
        limiter.recordFailure("account:a", "203.0.113.9");
        limiter.recordFailure("account:a", "203.0.113.9");
        assertThatNoException().isThrownBy(() -> limiter.check("account:a", "alice", "203.0.113.9"));
    }

    @Test
    void unknownAccountsAreCountedByTheNameTyped() {
        assertThat(LoginLimiter.accountKey(null, "Alice")).isEqualTo("login:alice");
        assertThat(LoginLimiter.accountKey("42", "Alice")).isEqualTo("account:42");
    }

    @Test
    void localCountsStartAWindowAtTheFirstFailure() {
        MovingClock clock = new MovingClock();
        LocalFailureCounter counter = new LocalFailureCounter(clock);
        counter.increment("k", Duration.ofMinutes(15));
        clock.now = clock.now.plus(Duration.ofMinutes(10));
        counter.increment("k", Duration.ofMinutes(15));

        assertThat(counter.get("k")).isEqualTo(new FailureCounter.Count(2, Duration.ofMinutes(5)));
        clock.now = clock.now.plus(Duration.ofMinutes(5));
        assertThat(counter.get("k")).isEqualTo(FailureCounter.Count.NONE);
    }

    @Test
    void aCounterThatFailsLetsLoginsThrough() {
        FailureCounter broken = new FailureCounter() {
            @Override
            public Count get(String key) {
                throw new IllegalStateException("down");
            }

            @Override
            public void increment(String key, Duration window) {
                throw new IllegalStateException("down");
            }

            @Override
            public void reset(String key) {
                throw new IllegalStateException("down");
            }
        };
        LoginLimiter limiter = new LoginLimiter(broken, PROPS);

        assertThatNoException().isThrownBy(() -> {
            limiter.check("account:x", "alice", "203.0.113.9");
            limiter.recordFailure("account:x", "203.0.113.9");
            limiter.recordSuccess("account:x");
        });
    }

    @Test
    void messagesRoundUpToWholeMinutes() {
        assertThat(LoginLimiter.message(30)).isEqualTo("Too many failed sign-in attempts. Try again in a minute.");
        assertThat(LoginLimiter.message(60)).isEqualTo("Too many failed sign-in attempts. Try again in 1 minute.");
        assertThat(LoginLimiter.message(61)).isEqualTo("Too many failed sign-in attempts. Try again in 2 minutes.");
    }

    private static final class MovingClock extends Clock {
        Instant now = Instant.parse("2026-12-09T12:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
