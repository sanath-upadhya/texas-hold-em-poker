package com.poker.holdem.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Full application with MockMvc and a real PostgreSQL. Each test runs in a transaction that is
 * rolled back afterwards, so tests don't see each other's users.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = "app.auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes")
public abstract class ApiTestBase {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = SharedPostgres.INSTANCE;
}
