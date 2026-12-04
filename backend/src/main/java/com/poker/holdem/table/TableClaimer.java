package com.poker.holdem.table;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Keeps this server's share of the tables: every {@code renew-interval} it renews its leases
 * (dropping any table it lost), records a heartbeat, and claims free tables (ones never run, or
 * whose server stopped or died) up to {@code max-tables}. The first round runs at startup, so a
 * single server has every table open before it takes requests.
 */
@Component
public class TableClaimer {

    private static final Logger log = LoggerFactory.getLogger(TableClaimer.class);

    private final TableService tables;
    private final TableLeases leases;
    private final ClusterProperties props;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("table-claimer").daemon().factory());

    public TableClaimer(TableService tables, TableLeases leases, ClusterProperties props) {
        this.tables = tables;
        this.leases = leases;
        this.props = props;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        leases.releaseLeftovers();
        log.info("Server joined: node={} maxTables={} autoClaim={}", leases.nodeId(), props.maxTables(),
                props.autoClaim());
        tick();
        long every = props.renewInterval().toMillis();
        scheduler.scheduleWithFixedDelay(this::tick, every, every, TimeUnit.MILLISECONDS);
    }

    /** One round: renew, heartbeat, claim. Never throws (the schedule would stop). */
    void tick() {
        try {
            Set<Long> lost = leases.renew();
            if (!lost.isEmpty()) {
                log.warn("Table leases lost on renewal: node={} tables={}", leases.nodeId(), lost);
            }
            if (props.autoClaim()) {
                claimFreeTables();
            }
            leases.heartbeat(tables.runningTables().size());
        } catch (RuntimeException e) {
            log.warn("Table lease round failed: node={} error={}", leases.nodeId(), e.toString());
        }
    }

    private void claimFreeTables() {
        List<Long> free = leases.claimable(props.maxTables() - tables.runningTables().size());
        for (long tableId : free) {
            try {
                tables.open(tableId);
            } catch (IllegalStateException e) {
                // Another server claimed it first.
            } catch (RuntimeException e) {
                log.error("Could not open table: table={} node={} error={}", tableId, leases.nodeId(), e.toString());
            }
        }
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
        try {
            leases.leave();
        } catch (RuntimeException e) {
            log.debug("Could not remove heartbeat: node={} error={}", leases.nodeId(), e.toString());
        }
    }
}
