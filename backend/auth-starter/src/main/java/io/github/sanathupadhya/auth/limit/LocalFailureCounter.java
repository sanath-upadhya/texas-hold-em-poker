package io.github.sanathupadhya.auth.limit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Failure counts in this server's memory: a single server without Valkey, and tests. */
public class LocalFailureCounter implements FailureCounter {

    /** Past this many keys, ended windows are swept out on the next increment. */
    private static final int SWEEP_AT = 10_000;

    private record Window(long failures, Instant ends) {
    }

    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public LocalFailureCounter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Count get(String key) {
        Window w = windows.get(key);
        Instant now = clock.instant();
        if (w == null || !w.ends().isAfter(now)) {
            return Count.NONE;
        }
        return new Count(w.failures(), Duration.between(now, w.ends()));
    }

    @Override
    public void increment(String key, Duration window) {
        Instant now = clock.instant();
        if (windows.size() > SWEEP_AT) {
            windows.values().removeIf(w -> !w.ends().isAfter(now));
        }
        windows.compute(key, (k, w) -> w == null || !w.ends().isAfter(now)
                ? new Window(1, now.plus(window))
                : new Window(w.failures() + 1, w.ends()));
    }

    @Override
    public void reset(String key) {
        windows.remove(key);
    }

    /** Forgets every count (tests). */
    public void clear() {
        windows.clear();
    }
}
