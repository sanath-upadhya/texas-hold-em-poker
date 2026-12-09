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

    /**
     * Spring keeps one context per test configuration for the whole run, each with its own pool
     * of up to 10 connections, so the default limit of 100 connections runs out as test classes
     * with their own settings are added.
     */
    public static final PostgreSQLContainer INSTANCE = new PostgreSQLContainer("postgres:16")
            .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=300");

    static {
        INSTANCE.start();
    }

    private SharedPostgres() {
    }
}
