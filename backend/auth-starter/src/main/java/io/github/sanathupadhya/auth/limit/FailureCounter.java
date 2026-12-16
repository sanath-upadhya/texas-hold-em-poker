package io.github.sanathupadhya.auth.limit;

import java.time.Duration;

/** Counts failures per key in fixed windows that start at a key's first failure. */
public interface FailureCounter extends AutoCloseable {

    /** The key's failures in its current window, and how long until that window ends. */
    record Count(long failures, Duration remaining) {
        public static final Count NONE = new Count(0, Duration.ZERO);
    }

    Count get(String key);

    /** Adds one failure; the first one starts a window of {@code window}. */
    void increment(String key, Duration window);

    void reset(String key);

    @Override
    default void close() {
    }
}
