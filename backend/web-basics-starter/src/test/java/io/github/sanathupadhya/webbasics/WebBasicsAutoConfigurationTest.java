package io.github.sanathupadhya.webbasics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

class WebBasicsAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(WebBasicsAutoConfiguration.class));

    @Test
    void wiresAUtcClockErrorsAndTheRequestLog() {
        runner.run(context -> {
            assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneOffset.UTC);
            assertThat(context).hasSingleBean(ProblemDetailsAdvice.class);
            assertThat(context).hasSingleBean(RequestLoggingFilter.class);
            assertThat(context.getBean(FilterRegistrationBean.class).isEnabled()).isTrue();
        });
    }

    @Test
    void backsOffForTheAppsOwnClock() {
        Clock fixed = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        runner.withBean(Clock.class, () -> fixed)
                .run(context -> assertThat(context.getBean(Clock.class)).isSameAs(fixed));
    }

    @Test
    void leavesTheFilterToTheSecurityChainWhenAsked() {
        runner.withPropertyValues("web-basics.request-log.security-chain=true")
                .run(context -> assertThat(context.getBean(FilterRegistrationBean.class).isEnabled()).isFalse());
    }

    @Test
    void requestLogCanBeSwitchedOff() {
        runner.withPropertyValues("web-basics.request-log.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(RequestLoggingFilter.class));
    }
}
