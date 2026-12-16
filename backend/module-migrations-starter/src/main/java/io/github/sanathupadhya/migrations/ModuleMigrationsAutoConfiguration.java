package io.github.sanathupadhya.migrations;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;

/**
 * Runs the feature modules' own migrations ({@link ModuleMigration} beans) right after the app's
 * own Flyway migrations, at the same moment: before JPA starts, so Hibernate's schema validation
 * sees the modules' tables too. It does so by providing the {@link FlywayMigrationStrategy}; an app
 * with its own strategy calls {@link ModuleMigrations#migrate} itself.
 */
@AutoConfiguration(before = FlywayAutoConfiguration.class)
@ConditionalOnClass(Flyway.class)
@EnableConfigurationProperties(ModuleMigrationProperties.class)
public class ModuleMigrationsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ModuleMigrations moduleMigrations(ObjectProvider<ModuleMigration> modules, ModuleMigrationProperties props) {
        return new ModuleMigrations(modules.orderedStream().toList(), props);
    }

    @Bean
    @ConditionalOnMissingBean
    FlywayMigrationStrategy moduleMigrationsStrategy(ModuleMigrations moduleMigrations) {
        return flyway -> {
            flyway.migrate();
            moduleMigrations.migrate(flyway.getConfiguration().getDataSource());
        };
    }
}
