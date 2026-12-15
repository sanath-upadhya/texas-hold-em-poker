package com.poker.holdem.auth.limit;

import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LoginLimitProperties.class)
public class LoginLimitConfiguration {

    /** Valkey when {@code app.bus.valkey-url} is set, so all servers share the counts. */
    @Bean(destroyMethod = "close")
    FailureCounter loginFailureCounter(@Value("${app.bus.valkey-url:}") String valkeyUrl, Clock clock) {
        return valkeyUrl.isBlank() ? new LocalFailureCounter(clock) : new ValkeyFailureCounter(valkeyUrl);
    }

    @Bean
    LoginLimiter loginLimiter(FailureCounter loginFailureCounter, LoginLimitProperties props) {
        return new LoginLimiter(loginFailureCounter, props);
    }
}
