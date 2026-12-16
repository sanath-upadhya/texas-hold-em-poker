package io.github.sanathupadhya.auth;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.sanathupadhya.auth.limit.FailureCounter;
import io.github.sanathupadhya.auth.limit.LocalFailureCounter;
import io.github.sanathupadhya.auth.web.LoginController;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** Which beans the starter adds. */
class AuthAutoConfigurationTest {

    private final WebApplicationContextRunner web = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AuthAutoConfiguration.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withPropertyValues("auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes");

    @Test
    void wiresLoginFromTheAppsAccounts() {
        web.withBean(AuthAccounts.class, TestAccounts::new).run(context -> assertThat(context)
                .hasSingleBean(LoginService.class).hasSingleBean(AccountJwtConverter.class)
                .hasSingleBean(LoginController.class).hasSingleBean(JwtDecoder.class)
                .hasSingleBean(PasswordEncoder.class).hasSingleBean(AuthProblemsAdvice.class)
                .getBean(FailureCounter.class).isInstanceOf(LocalFailureCounter.class));
    }

    @Test
    void theLoginEndpointCanBeTurnedOff() {
        web.withBean(AuthAccounts.class, TestAccounts::new).withPropertyValues("auth.web=false")
                .run(context -> assertThat(context).hasSingleBean(LoginService.class)
                        .doesNotHaveBean(LoginController.class));
    }

    @Test
    void noLoginWithoutAccounts() {
        web.run(context -> assertThat(context).hasNotFailed().hasSingleBean(AccessTokens.class)
                .doesNotHaveBean(LoginService.class).doesNotHaveBean(LoginController.class)
                .doesNotHaveBean(AccountJwtConverter.class));
    }

    @Test
    void noEndpointOutsideAWebApp() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(AuthAutoConfiguration.class))
                .withBean(Clock.class, Clock::systemUTC).withBean(AuthAccounts.class, TestAccounts::new)
                .withPropertyValues("auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes")
                .run(context -> assertThat(context).hasSingleBean(LoginService.class)
                        .doesNotHaveBean(LoginController.class));
    }

    @Test
    void refusesToStartWithoutASecret() {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(AuthAutoConfiguration.class))
                .withBean(Clock.class, Clock::systemUTC)
                .run(context -> assertThat(context).hasFailed());
    }
}
