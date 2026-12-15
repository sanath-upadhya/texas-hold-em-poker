package com.poker.holdem.table;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({TableRuntimeProperties.class, ClusterProperties.class, PublicTableProperties.class,
    PrivateTableProperties.class})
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
    TableLeases tableLeases(JdbcClient jdbc, ClusterProperties cluster) {
        return new TableLeases(jdbc, cluster);
    }

    @Bean
    BotPolicy botPolicy() {
        return new SimpleBotPolicy();
    }
}
