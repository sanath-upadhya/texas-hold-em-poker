package io.github.sanathupadhya.migrations;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class ModuleMigrationsAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    FlywayAutoConfiguration.class, ModuleMigrationsAutoConfiguration.class))
            .withPropertyValues("spring.datasource.username=" + TestDatabases.POSTGRES.getUsername(),
                    "spring.datasource.password=" + TestDatabases.POSTGRES.getPassword());

    @Test
    void modulesRunRightAfterTheAppsOwnMigrations() {
        runner.withPropertyValues("spring.datasource.url=" + TestDatabases.newDatabaseUrl(),
                        "module-migrations.modules.tags.baseline-version=1")
                .withBean("notes", ModuleMigration.class, () -> ModuleMigration.of("notes"))
                .withBean("tags", ModuleMigration.class, () -> ModuleMigration.of("tags"))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(FlywayMigrationStrategy.class);
                    JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
                    // The app's Flyway reads db/migration only, not db/modules.
                    assertThat(jdbc.sql("SELECT version FROM flyway_schema_history WHERE success")
                            .query(String.class).list()).containsExactly("1");
                    // No baseline set: every script runs, after the app's tables exist.
                    assertThat(jdbc.sql("SELECT version FROM flyway_notes_history WHERE type = 'SQL' ORDER BY installed_rank")
                            .query(String.class).list()).containsExactly("1", "2");
                    // Baseline 1 (the database already had the module's V1): V1 is not run.
                    assertThat(jdbc.sql("SELECT type FROM flyway_tags_history").query(String.class).list())
                            .containsExactly("BASELINE");
                    assertThat(jdbc.sql("SELECT to_regclass('tags') IS NULL").query(Boolean.class).single()).isTrue();
                });
    }

    @Test
    void withoutModulesTheAppsMigrationsRunAsBefore() {
        runner.withPropertyValues("spring.datasource.url=" + TestDatabases.newDatabaseUrl())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    JdbcClient jdbc = JdbcClient.create(context.getBean(DataSource.class));
                    assertThat(jdbc.sql("SELECT to_regclass('app_things') IS NOT NULL").query(Boolean.class).single())
                            .isTrue();
                    assertThat(context.getBean(ModuleMigrations.class).modules()).isEmpty();
                });
    }
}
