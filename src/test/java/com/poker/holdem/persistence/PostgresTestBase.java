package com.poker.holdem.persistence;

import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Runs repository tests against a real PostgreSQL in Docker. Flyway applies the migrations and
 * Hibernate validates every entity against the resulting schema.
 *
 * <p>One container is shared by all test classes (it is not stopped between classes, because
 * Spring caches the application context and its connection pool across them). Testcontainers
 * removes it when the JVM exits.
 *
 * <p>Skipped (not failed) when Docker isn't available locally; CI always has Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
abstract class PostgresTestBase {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    static {
        POSTGRES.start();
    }
}
