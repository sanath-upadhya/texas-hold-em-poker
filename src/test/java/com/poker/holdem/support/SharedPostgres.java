package com.poker.holdem.support;

import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One PostgreSQL container for the whole test run, shared by every test base class. It is never
 * stopped explicitly (Spring caches contexts that hold connections to it); Testcontainers removes
 * it when the JVM exits.
 *
 * <p>Only touch this from classes annotated {@code @Testcontainers(disabledWithoutDocker = true)},
 * so it is never started when Docker is unavailable.
 */
public final class SharedPostgres {

    public static final PostgreSQLContainer INSTANCE = new PostgreSQLContainer("postgres:16");

    static {
        INSTANCE.start();
    }

    private SharedPostgres() {
    }
}
