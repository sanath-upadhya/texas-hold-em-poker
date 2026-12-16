package io.github.sanathupadhya.chat;

import io.github.sanathupadhya.chat.web.MuteController;
import io.github.sanathupadhya.migrations.ModuleMigration;
import io.github.sanathupadhya.users.UserDirectory;
import java.time.Clock;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Chat, wired from the app's {@link UserDirectory} (required), a {@link JdbcClient}, a transaction
 * manager and a {@link Clock} (web-basics-starter's, unless the app has its own), and a
 * {@link ChatRoomAccess} if the app has one. Adds the {@code chat_messages} and {@code chat_mutes}
 * tables through module-migrations-starter ({@code db/modules/chat}) and the mutes REST API unless
 * {@code chat.web=false}.
 */
@AutoConfiguration(after = JdbcClientAutoConfiguration.class,
        afterName = {"io.github.sanathupadhya.webbasics.WebBasicsAutoConfiguration",
                "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration",
                "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
                "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"})
@EnableConfigurationProperties(ChatProperties.class)
public class ChatAutoConfiguration {

    /** The module's own migrations: the {@code chat_messages} and {@code chat_mutes} tables. */
    @Bean
    ModuleMigration chatMigration() {
        return ModuleMigration.of("chat");
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({UserDirectory.class, JdbcClient.class})
    Chat chat(JdbcClient jdbc, Clock clock, ChatProperties props, UserDirectory users,
              ObjectProvider<ChatRoomAccess> access) {
        return new Chat(jdbc, clock, props, users, access.getIfAvailable(() -> (room, userId) -> { }));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({UserDirectory.class, JdbcClient.class, PlatformTransactionManager.class})
    ChatMutes chatMutes(JdbcClient jdbc, UserDirectory users, Clock clock, ChatProperties props,
                        PlatformTransactionManager transactions) {
        return new ChatMutes(jdbc, users, clock, props, new TransactionTemplate(transactions));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(ChatMutes.class)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "chat", name = "web", havingValue = "true", matchIfMissing = true)
    MuteController muteController(ChatMutes mutes) {
        return new MuteController(mutes);
    }
}
