package com.poker.holdem.auth.limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.support.SharedValkey;
import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.limit.FailureCounter;
import io.github.sanathupadhya.auth.limit.LoginLimiter;
import io.github.sanathupadhya.auth.limit.ValkeyFailureCounter;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

/** auth-starter's Valkey counter against a real Valkey (the in-memory one is tested in the starter). */
@Testcontainers(disabledWithoutDocker = true)
class FailureCounterTest {

    private static final AuthProperties.LoginLimit PROPS =
            new AuthProperties.LoginLimit(true, 3, 5, Duration.ofMinutes(15), "");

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
}
