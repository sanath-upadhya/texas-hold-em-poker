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
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Keeps this server's share of the tables. Every {@code renew-interval} it renews its leases
 * (dropping any table it lost), records a heartbeat, and claims free tables (ones never run, or
 * whose server stopped, died or handed them off):
 *
 * <ul>
 *   <li>up to its fair share, the open tables spread evenly over the live servers;
 *   <li>beyond that, up to {@code max-tables}, only tables nobody else took for two rounds, so a
 *       table handed off for balance doesn't come straight back.
 * </ul>
 *
 * <p>Every {@code rebalance-interval} it checks whether it runs more than 10% over the average
 * and, if so, hands its quietest tables off (at most {@code rebalance-max-moves} per round) until
 * it is down to its fair share; servers below their share claim them. On a graceful shutdown it
 * stops claiming, leaves the cluster and hands every table off, letting running hands finish
 * for up to {@code shutdown-wait}.
 *
 * <p>The first round runs at startup, so a single server has every table open before it takes
 * requests.
 */
@Component
public class TableClaimer {

    private static final Logger log = LoggerFactory.getLogger(TableClaimer.class);

    private final TableService tables;
    private final TableLeases leases;
    private final PrivateTables privateTables;
    private final ClusterProperties props;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("table-claimer").daemon().factory());
    private final int roundsPerRebalance;
    private int round;
    private volatile boolean leaving;

    public TableClaimer(TableService tables, TableLeases leases, PrivateTables privateTables, ClusterProperties props) {
        this.tables = tables;
        this.privateTables = privateTables;
        this.leases = leases;
        this.props = props;
        this.roundsPerRebalance = (int) Math.max(1,
                Math.ceilDiv(props.rebalanceInterval().toMillis(), props.renewInterval().toMillis()));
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

    /** One round: renew, heartbeat, claim, and now and then rebalance. Never throws (the schedule would stop). */
    void tick() {
        if (leaving) {
            return;
        }
        try {
            Set<Long> lost = leases.renew();
            if (!lost.isEmpty()) {
                log.warn("Table leases lost on renewal: node={} tables={}", leases.nodeId(), lost);
            }
            stopClosedTables();
            finishClosingTables();
            tables.removeBarredPlayers();
            tables.removeAwayPlayers();
            leases.heartbeat(tables.runningTables().size(), props.maxTables());
            if (props.autoClaim()) {
                claimTables();
                if (++round % roundsPerRebalance == 0) {
                    rebalance();
                }
            }
        } catch (RuntimeException e) {
            log.warn("Table lease round failed: node={} error={}", leases.nodeId(), e.toString());
        }
    }

    /** Stops running tables that the table manager closed (nobody sits there). */
    private void stopClosedTables() {
        for (long tableId : leases.closedAmong(tables.runningTables())) {
            tables.close(tableId);
            log.info("Closed table stopped: table={} node={}", tableId, leases.nodeId());
        }
    }

    /** Closes the private tables here that their host closed, once their hand ends. */
    private void finishClosingTables() {
        for (long tableId : privateTables.closingAmong(tables.runningTables())) {
            tables.closeAfterHand(tableId);
        }
    }

    /** Claims free tables: up to the fair share, then ones that nobody else took for a while. */
    void claimTables() {
        TableLeases.Cluster cluster = leases.cluster();
        int share = Math.min(props.maxTables(), cluster.fairShare());
        open(leases.claimable(share - tables.runningTables().size()));
        open(leases.claimable(props.maxTables() - tables.runningTables().size(),
                props.renewInterval().multipliedBy(2)));
    }

    /**
     * If this server runs more than {@link ClusterProperties#REBALANCE_THRESHOLD} over the
     * average, hands its quietest tables off down to its fair share (a few per round).
     *
     * @return the tables it started handing off
     */
    List<Long> rebalance() {
        TableLeases.Cluster cluster = leases.cluster();
        int mine = tables.runningTables().size() - tables.handoffsInProgress();
        int moves = tablesToHandOff(mine, cluster, props.rebalanceMaxMoves());
        if (moves == 0) {
            return List.of();
        }
        List<Long> moving = tables.quietestTables().stream().limit(moves).toList();
        log.info("Rebalancing tables: node={} running={} share={} servers={} handingOff={}",
                leases.nodeId(), mine, cluster.fairShare(), cluster.servers(), moving);
        moving.forEach(tables::handOff);
        return moving;
    }

    /**
     * How many tables a server running {@code mine} should hand off this round: none unless it
     * runs more than 10% over the average, then down to its fair share, at most {@code maxMoves}.
     */
    static int tablesToHandOff(int mine, TableLeases.Cluster cluster, int maxMoves) {
        if (cluster.servers() < 2) {
            return 0;
        }
        double average = (double) cluster.openTables() / cluster.servers();
        if (mine <= average * (1 + ClusterProperties.REBALANCE_THRESHOLD)) {
            return 0;
        }
        return Math.max(0, Math.min(maxMoves, mine - cluster.fairShare()));
    }

    private void open(List<Long> free) {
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

    /**
     * Graceful shutdown, before the web server and the table bus stop: leave the cluster (so the
     * others count one server fewer and take the tables) and hand every table off.
     */
    @EventListener(ContextClosedEvent.class)
    public void shutdown() {
        if (leaving || !props.autoClaim()) {
            return;
        }
        leaving = true;
        scheduler.shutdownNow();
        int running = tables.runningTables().size();
        log.info("Server leaving, handing off tables: node={} tables={} wait={}s", leases.nodeId(), running,
                props.shutdownWait().toSeconds());
        leaveCluster();
        tables.handOffAll(props.shutdownWait());
        log.info("Server left: node={}", leases.nodeId());
    }

    @PreDestroy
    void stop() {
        leaving = true;
        scheduler.shutdownNow();
        leaveCluster();
    }

    private void leaveCluster() {
        try {
            leases.leave();
        } catch (RuntimeException e) {
            log.debug("Could not remove heartbeat: node={} error={}", leases.nodeId(), e.toString());
        }
    }
}
