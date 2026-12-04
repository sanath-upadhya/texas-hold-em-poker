package com.poker.holdem.table;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TableRuntimeProperties.class)
public class TableConfiguration {

    /** One small pool runs every table's timers; the work itself goes to each table's own thread. */
    @Bean(destroyMethod = "shutdownNow")
    ScheduledExecutorService tableTimerExecutor() {
        return Executors.newScheduledThreadPool(2, Thread.ofPlatform().name("table-timers-", 0).daemon().factory());
    }

    @Bean
    TableTimers tableTimers(ScheduledExecutorService tableTimerExecutor) {
        return TableTimers.using(tableTimerExecutor);
    }

    @Bean
    BotPolicy botPolicy() {
        return new SimpleBotPolicy();
    }
}
