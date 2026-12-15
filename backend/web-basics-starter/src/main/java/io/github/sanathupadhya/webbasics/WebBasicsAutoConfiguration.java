package io.github.sanathupadhya.webbasics;

import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * What every web app here starts with: a UTC {@link Clock} bean (inject it instead of calling
 * {@code Instant.now()}, so tests can move time), RFC 9457 problem-details errors
 * ({@link ProblemDetailsAdvice}) and a request log with request ids ({@link RequestLoggingFilter}).
 * Each piece backs off when the app defines its own bean.
 */
@AutoConfiguration
@EnableConfigurationProperties(WebBasicsProperties.class)
public class WebBasicsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class Web {

        @Bean
        @ConditionalOnMissingBean
        ProblemDetailsAdvice problemDetailsAdvice() {
            return new ProblemDetailsAdvice();
        }

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnProperty(prefix = "web-basics.request-log", name = "enabled", matchIfMissing = true)
        RequestLoggingFilter requestLoggingFilter(WebBasicsProperties properties,
                ObjectProvider<RequestUserResolver> users) {
            WebBasicsProperties.RequestLog settings = properties.getRequestLog();
            return new RequestLoggingFilter(settings.getLoggerName(),
                    users.getIfAvailable(() -> request -> null), settings.getSkipPaths());
        }

        /**
         * Spring Boot would register the filter bean as a servlet filter on its own; this decides
         * whether it does (first in line) or leaves it to the app's security chain.
         */
        @Bean
        @ConditionalOnProperty(prefix = "web-basics.request-log", name = "enabled", matchIfMissing = true)
        FilterRegistrationBean<RequestLoggingFilter> requestLoggingFilterRegistration(
                RequestLoggingFilter filter, WebBasicsProperties properties) {
            FilterRegistrationBean<RequestLoggingFilter> registration = new FilterRegistrationBean<>(filter);
            registration.setEnabled(!properties.getRequestLog().isSecurityChain());
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return registration;
        }
    }
}
