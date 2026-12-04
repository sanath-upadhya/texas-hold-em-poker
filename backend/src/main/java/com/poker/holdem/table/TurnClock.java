package com.poker.holdem.table;

import java.time.Duration;
import java.time.Instant;

/**
 * The action clock of the person to act: their turn started at {@code startedAt}, they have
 * {@code actionTimeout} and then {@code timeBank} more. {@link #NONE} when no person is to act
 * (between hands, or a bot is thinking).
 */
public record TurnClock(int seat, Instant startedAt, Duration actionTimeout, Duration timeBank) {

    public static final TurnClock NONE = new TurnClock(-1, Instant.EPOCH, Duration.ZERO, Duration.ZERO);

    public boolean running() {
        return seat >= 0;
    }

    /** Time left of the action timeout at {@code now} (zero once it's spent). */
    public Duration actionLeft(Instant now) {
        Duration left = actionTimeout.minus(elapsed(now));
        return left.isNegative() ? Duration.ZERO : left;
    }

    /** Time bank left at {@code now}: it only starts going down once the action timeout is spent. */
    public Duration timeBankLeft(Instant now) {
        Duration over = elapsed(now).minus(actionTimeout);
        Duration left = over.isNegative() ? timeBank : timeBank.minus(over);
        return left.isNegative() ? Duration.ZERO : left;
    }

    private Duration elapsed(Instant now) {
        Duration elapsed = Duration.between(startedAt, now);
        return elapsed.isNegative() ? Duration.ZERO : elapsed;
    }
}
