package com.poker.holdem.config;

import com.poker.holdem.auth.registration.RegistrationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Scheduled jobs. The {@code Clock} bean (replaceable in tests to check expiry precisely) comes
 * from web-basics-starter.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(RegistrationProperties.class)
public class TimeConfig {
}
