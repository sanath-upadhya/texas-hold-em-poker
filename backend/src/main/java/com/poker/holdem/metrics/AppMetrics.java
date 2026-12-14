package com.poker.holdem.metrics;

import com.poker.holdem.table.practice.BotDifficulty;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;

/**
 * The app's own counters and timers, served with the JVM, HTTP and database pool metrics at
 * {@code /actuator/prometheus} (names there end in {@code _total} for counters, {@code _seconds}
 * for timers). They go to Micrometer's global registry, which Spring Boot connects to its own: no
 * code needs a registry passed in, and in plain unit tests (no Spring) they count into nothing.
 *
 * <p>Gauges (how many of something right now) are in {@link AppGauges}.
 */
public final class AppMetrics {

    private AppMetrics() {}

    /**
     * Creates every counter at 0, so each series exists from the start: a graph shows 0 rather
     * than "No data", and a rate or an alert works from the first event.
     */
    static void preregister(MeterRegistry registry) {
        for (String result : new String[] {"success", "wrong_password", "unknown_user", "password_too_long",
                "locked", "rate_limited"}) {
            Counter.builder("holdem.logins").tag("result", result).register(registry);
        }
        Counter.builder("holdem.signups").register(registry);
        Counter.builder("holdem.invite.signups").register(registry);
        Counter.builder("holdem.invite.code.pauses").register(registry);
        for (String result : new String[] {"paid", "held", "not_paid", "expired"}) {
            Counter.builder("holdem.invite.bonuses").tag("result", result).register(registry);
        }
        for (String kind : new String[] {"verification", "password_reset"}) {
            for (String result : new String[] {"sent", "failed"}) {
                Counter.builder("holdem.emails").tag("kind", kind).tag("result", result).register(registry);
            }
        }
        for (String kind : new String[] {"table", "practice"}) {
            Counter.builder("holdem.hands").tag("kind", kind).register(registry);
        }
        Counter.builder("holdem.action.timeouts").register(registry);
        Counter.builder("holdem.table.leases.claimed").register(registry);
        Counter.builder("holdem.table.handoffs").register(registry);
        for (String what : new String[] {"request", "listener", "message"}) {
            Counter.builder("holdem.bus.errors").tag("what", what).register(registry);
        }
        for (BotDifficulty difficulty : BotDifficulty.values()) {
            Counter.builder("holdem.bot.model.fallbacks").tag("difficulty", difficulty.name()).register(registry);
        }
        for (String verdict : new String[] {"GOOD", "COULD_BE_BETTER", "COSTLY"}) {
            Counter.builder("holdem.coach.verdicts").tag("verdict", verdict).register(registry);
        }
    }

    /**
     * A login attempt: {@code success}, {@code wrong_password}, {@code unknown_user},
     * {@code password_too_long}, {@code locked} or {@code rate_limited}.
     */
    public static void login(String result) {
        Metrics.counter("holdem.logins", "result", result).increment();
    }

    /** A new account, once its email address was confirmed. */
    public static void signUp() {
        Metrics.counter("holdem.signups").increment();
    }

    /** A new account that came through an invite (a player's own or a private table's link). */
    public static void inviteSignUp() {
        Metrics.counter("holdem.invite.signups").increment();
    }

    /** A personal invite code paused for bringing too many sign-ups at once. */
    public static void inviteCodePaused() {
        Metrics.counter("holdem.invite.code.pauses").increment();
    }

    /** An invite bonus decided: {@code paid}, {@code held}, {@code not_paid} (monthly cap) or {@code expired}. */
    public static void inviteBonus(String result) {
        Metrics.counter("holdem.invite.bonuses", "result", result).increment();
    }

    /** An email with a code: {@code kind} {@code verification} or {@code password_reset}, {@code sent} or not. */
    public static void email(String kind, boolean sent) {
        Metrics.counter("holdem.emails", "kind", kind, "result", sent ? "sent" : "failed").increment();
    }

    /** A hand that finished: {@code kind} {@code table} (public or private) or {@code practice}. */
    public static void handFinished(String kind) {
        Metrics.counter("holdem.hands", "kind", kind).increment();
    }

    /** A player ran out of time (action clock and time bank) and was folded or checked. */
    public static void actionTimeout() {
        Metrics.counter("holdem.action.timeouts").increment();
    }

    /** How long work waited on a table's thread before it ran (players' commands, timers, bots). */
    public static void tableWait(Duration waited) {
        Timer.builder("holdem.table.wait")
                .description("Time work waited for a table's thread")
                .publishPercentileHistogram()
                .minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(10))
                .register(Metrics.globalRegistry)
                .record(waited);
    }

    /** This server took a table's lease (a new table, a takeover or a rebalance). */
    public static void leaseClaimed() {
        Metrics.counter("holdem.table.leases.claimed").increment();
    }

    /** This server handed a table to another one (rebalancing or shutting down). */
    public static void tableHandedOff() {
        Metrics.counter("holdem.table.handoffs").increment();
    }

    /** A message between the servers that failed: {@code what} {@code request}, {@code listener} or {@code message}. */
    public static void busError(String what) {
        Metrics.counter("holdem.bus.errors", "what", what).increment();
    }

    /** A practice bot that should have played the trained model played its rules instead. */
    public static void botModelFallback(String difficulty) {
        Metrics.counter("holdem.bot.model.fallbacks", "difficulty", difficulty).increment();
    }

    /** How long the practice coach took to work out a hint (on the table's thread). */
    public static void coachHint(long millis) {
        Timer.builder("holdem.coach.hint")
                .description("Time the practice coach took for a hint")
                .publishPercentileHistogram()
                .minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(1))
                .register(Metrics.globalRegistry)
                .record(Duration.ofMillis(millis));
    }

    /** The coach's verdict on a practice move: {@code GOOD}, {@code COULD_BE_BETTER} or {@code COSTLY}. */
    public static void coachVerdict(String verdict) {
        Metrics.counter("holdem.coach.verdicts", "verdict", verdict).increment();
    }
}
