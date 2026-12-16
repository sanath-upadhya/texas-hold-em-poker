package io.github.sanathupadhya.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.sanathupadhya.chat.web.MuteController;
import io.github.sanathupadhya.users.UserDirectory;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/** Which beans the starter adds, without a database. */
class ChatWebTest {

    private final WebApplicationContextRunner web = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ChatAutoConfiguration.class))
            .withBean(JdbcClient.class, () -> mock(JdbcClient.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(Clock.class, Clock::systemUTC);

    @Test
    void servesTheMutesApiInAWebApp() {
        web.withBean(UserDirectory.class, () -> mock(UserDirectory.class)).run(context -> assertThat(context)
                .hasSingleBean(Chat.class).hasSingleBean(ChatMutes.class).hasSingleBean(MuteController.class));
    }

    @Test
    void theApiCanBeTurnedOff() {
        web.withBean(UserDirectory.class, () -> mock(UserDirectory.class)).withPropertyValues("chat.web=false")
                .run(context -> assertThat(context).hasSingleBean(ChatMutes.class)
                        .doesNotHaveBean(MuteController.class));
    }

    @Test
    void noApiOutsideAWebApp() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(ChatAutoConfiguration.class))
                .withBean(JdbcClient.class, () -> mock(JdbcClient.class))
                .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .withBean(Clock.class, Clock::systemUTC)
                .withBean(UserDirectory.class, () -> mock(UserDirectory.class))
                .run(context -> assertThat(context).hasSingleBean(Chat.class).doesNotHaveBean(MuteController.class));
    }

    @Test
    void nothingWithoutAUserDirectory() {
        web.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(Chat.class)
                .doesNotHaveBean(ChatMutes.class).doesNotHaveBean(MuteController.class));
    }

    @Test
    void settingsAreChecked() {
        web.withBean(UserDirectory.class, () -> mock(UserDirectory.class)).withPropertyValues("chat.max-length=0")
                .run(context -> assertThat(context).hasFailed());
    }
}
