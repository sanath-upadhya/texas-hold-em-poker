package io.github.sanathupadhya.migrations;

import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** One Postgres container for the run; each test gets its own empty database in it. */
final class TestDatabases {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16")
            .withCommand("postgres", "-c", "fsync=off");

    private TestDatabases() {
    }

    /** A new empty database; call only from tests that are skipped without Docker. */
    static String newDatabaseUrl() {
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
        }
        String name = "t_" + UUID.randomUUID().toString().replace("-", "");
        JdbcClient.create(dataSource(POSTGRES.getJdbcUrl())).sql("CREATE DATABASE " + name).update();
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1");
    }

    static DataSource dataSource(String url) {
        return new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
