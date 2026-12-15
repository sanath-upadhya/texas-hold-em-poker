package com.poker.holdem.support;

import org.testcontainers.containers.GenericContainer;

/**
 * One Valkey container for the whole test run, like {@link SharedPostgres}. Only touch this from
 * classes annotated {@code @Testcontainers(disabledWithoutDocker = true)}.
 */
public final class SharedValkey {

    private static final GenericContainer<?> INSTANCE =
            new GenericContainer<>("valkey/valkey:8-alpine").withExposedPorts(6379);

    static {
        INSTANCE.start();
    }

    private SharedValkey() {
    }

    public static String url() {
        return "redis://" + INSTANCE.getHost() + ":" + INSTANCE.getMappedPort(6379);
    }
}
