package io.github.sanathupadhya.friends;

import io.github.sanathupadhya.friends.web.FriendController;
import io.github.sanathupadhya.migrations.ModuleMigration;
import io.github.sanathupadhya.users.UserDirectory;
import java.time.Clock;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Friends, wired from the app's {@link UserDirectory} (required), a {@link JdbcClient} and a
 * {@link Clock} (web-basics-starter's, unless the app has its own), and a {@link FriendPresence}
 * if the app has one. Adds the {@code friendships} table through module-migrations-starter
 * ({@code db/modules/friends}) and the REST API unless {@code friends.web=false}.
 */
@AutoConfiguration(after = JdbcClientAutoConfiguration.class,
        afterName = "io.github.sanathupadhya.webbasics.WebBasicsAutoConfiguration")
@EnableConfigurationProperties(FriendProperties.class)
public class FriendsAutoConfiguration {

    /** The module's own migrations: the {@code friendships} table. */
    @Bean
    ModuleMigration friendsMigration() {
        return ModuleMigration.of("friends");
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({UserDirectory.class, JdbcClient.class})
    Friends friends(JdbcClient jdbc, Clock clock, FriendProperties props, UserDirectory users,
                    ObjectProvider<FriendPresence> presence) {
        return new Friends(jdbc, clock, props, users,
                presence.getIfAvailable(() -> ids -> Map.of()));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(Friends.class)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "friends", name = "web", havingValue = "true", matchIfMissing = true)
    FriendController friendController(Friends friends) {
        return new FriendController(friends);
    }
}
