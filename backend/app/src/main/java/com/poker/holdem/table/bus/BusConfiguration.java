package com.poker.holdem.table.bus;

import com.poker.holdem.table.ClusterProperties;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class BusConfiguration {

    /** Valkey when {@code app.bus.valkey-url} is set (several servers), else in this process only. */
    @Bean(destroyMethod = "close")
    TableBus tableBus(@Value("${app.bus.valkey-url:}") String valkeyUrl, ClusterProperties cluster, Clock clock) {
        return valkeyUrl.isBlank()
                ? new LocalTableBus(cluster.nodeId(), clock)
                : new ValkeyTableBus(valkeyUrl, cluster.nodeId());
    }
}
