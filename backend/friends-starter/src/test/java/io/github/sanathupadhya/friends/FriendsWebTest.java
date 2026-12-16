package io.github.sanathupadhya.friends;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.sanathupadhya.friends.web.FriendController;
import io.github.sanathupadhya.users.UserDirectory;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Which beans the starter adds, without a database. */
class FriendsWebTest {

    private final WebApplicationContextRunner web = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FriendsAutoConfiguration.class))
            .withBean(JdbcClient.class, () -> mock(JdbcClient.class))
            .withBean(Clock.class, Clock::systemUTC);

    @Test
    void servesTheApiInAWebApp() {
        web.withBean(UserDirectory.class, () -> mock(UserDirectory.class))
                .run(context -> assertThat(context).hasSingleBean(Friends.class).hasSingleBean(FriendController.class));
    }

    @Test
    void theApiCanBeTurnedOff() {
        web.withBean(UserDirectory.class, () -> mock(UserDirectory.class)).withPropertyValues("friends.web=false")
                .run(context -> assertThat(context).hasSingleBean(Friends.class).doesNotHaveBean(FriendController.class));
    }

    @Test
    void noApiOutsideAWebApp() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(FriendsAutoConfiguration.class))
                .withBean(JdbcClient.class, () -> mock(JdbcClient.class)).withBean(Clock.class, Clock::systemUTC)
                .withBean(UserDirectory.class, () -> mock(UserDirectory.class))
                .run(context -> assertThat(context).hasSingleBean(Friends.class).doesNotHaveBean(FriendController.class));
    }

    @Test
    void nothingWithoutAUserDirectory() {
        web.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(Friends.class)
                .doesNotHaveBean(FriendController.class));
    }

    @Test
    void settingsAreChecked() {
        web.withBean(UserDirectory.class, () -> mock(UserDirectory.class)).withPropertyValues("friends.max-friends=0")
                .run(context -> assertThat(context).hasFailed());
    }
}
