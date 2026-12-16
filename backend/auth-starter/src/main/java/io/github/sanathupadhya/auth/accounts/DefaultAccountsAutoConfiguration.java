package io.github.sanathupadhya.auth.accounts;

import io.github.sanathupadhya.auth.AuthAccounts;
import io.github.sanathupadhya.migrations.ModuleMigration;
import io.github.sanathupadhya.users.UserDirectory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The starter's own {@code users} table ({@link JdbcAccounts}), only when the app has no accounts
 * of its own: no {@link AuthAccounts} and no {@link UserDirectory} bean.
 */
@AutoConfiguration(
        afterName = "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
        beforeName = "io.github.sanathupadhya.auth.AuthAutoConfiguration")
@ConditionalOnBean(JdbcClient.class)
@ConditionalOnMissingBean({AuthAccounts.class, UserDirectory.class})
public class DefaultAccountsAutoConfiguration {

    @Bean
    JdbcAccounts jdbcAccounts(JdbcClient jdbc) {
        return new JdbcAccounts(jdbc);
    }

    /** The {@code users} table. */
    @Bean
    ModuleMigration authAccountsMigration() {
        return ModuleMigration.of("auth-accounts");
    }
}
