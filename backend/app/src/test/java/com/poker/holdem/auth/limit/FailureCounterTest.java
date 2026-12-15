package com.poker.holdem.auth.limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.support.SharedValkey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class FailureCounterTest {

    private static final LoginLimitProperties PROPS =
            new LoginLimitProperties(true, 3, 5, Duration.ofMinutes(15));

    @Test
    void valkeyCountsAndExpiresWithTheWindow() throws Exception {
        try (ValkeyFailureCounter counter = new ValkeyFailureCounter(SharedValkey.url())) {
            String key = "test:" + UUID.randomUUID();
            assertThat(counter.get(key)).isEqualTo(FailureCounter.Count.NONE);

            counter.increment(key, Duration.ofMillis(800));
            counter.increment(key, Duration.ofMillis(800));
            FailureCounter.Count count = counter.get(key);
            assertThat(count.failures()).isEqualTo(2);
            assertThat(count.remaining()).isBetween(Duration.ofMillis(1), Duration.ofMillis(800));

            Thread.sleep(1000);
            assertThat(counter.get(key).failures()).isZero();

            counter.increment(key, Duration.ofMinutes(1));
            counter.reset(key);
            assertThat(counter.get(key).failures()).isZero();
        }
    }

    @Test
    void twoServersShareTheCountThroughValkey() {
        try (ValkeyFailureCounter a = new ValkeyFailureCounter(SharedValkey.url());
             ValkeyFailureCounter b = new ValkeyFailureCounter(SharedValkey.url())) {
            LoginLimiter onA = new LoginLimiter(a, PROPS);
            LoginLimiter onB = new LoginLimiter(b, PROPS);
            String account = "account:" + UUID.randomUUID();

            onA.recordFailure(account, "203.0.113.9");
            onB.recordFailure(account, "203.0.113.9");
            onA.recordFailure(account, "203.0.113.9");

            assertThatThrownBy(() -> onB.check(account, "alice", "192.0.2.1"))
                    .hasMessageContaining("Too many failed sign-in attempts");
        }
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
