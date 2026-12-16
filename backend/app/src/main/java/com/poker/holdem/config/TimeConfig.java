package com.poker.holdem.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Scheduled jobs. The {@code Clock} bean (replaceable in tests to check expiry precisely) comes
 * from web-basics-starter.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class TimeConfig {
}
