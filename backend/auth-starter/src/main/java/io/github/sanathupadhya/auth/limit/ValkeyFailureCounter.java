package io.github.sanathupadhya.auth.limit;

import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;

/**
 * Failure counts in Valkey, shared by every server: {@code INCR} a key, which expires when its
 * window ends.
 */
public class ValkeyFailureCounter implements FailureCounter {

    private static final String PREFIX = "login-failures:";

    private final RedisClient client;
    private final StatefulRedisConnection<String, String> connection;

    public ValkeyFailureCounter(String url) {
        this.client = RedisClient.create(url);
        this.connection = client.connect();
        connection.setTimeout(Duration.ofSeconds(2));
    }

    @Override
    public Count get(String key) {
        RedisCommands<String, String> redis = connection.sync();
        String value = redis.get(PREFIX + key);
        if (value == null) {
            return Count.NONE;
        }
        long ttlMillis = redis.pttl(PREFIX + key);
        return new Count(Long.parseLong(value), Duration.ofMillis(Math.max(ttlMillis, 0)));
    }

    @Override
    public void increment(String key, Duration window) {
        RedisCommands<String, String> redis = connection.sync();
        if (redis.incr(PREFIX + key) == 1) {
            redis.pexpire(PREFIX + key, window.toMillis());
        } else if (redis.pttl(PREFIX + key) < 0) {
            // The server stopped between INCR and PEXPIRE: don't let the key live forever.
            redis.pexpire(PREFIX + key, window.toMillis());
        }
    }

    @Override
    public void reset(String key) {
        connection.sync().del(PREFIX + key);
    }

    @Override
    public void close() {
        connection.close();
        client.shutdown();
    }
}
