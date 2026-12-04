package com.poker.holdem.table;

import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * How this server shares tables with the others, under {@code app.cluster}.
 *
 * @param nodeId this server's name; must be unique among running servers (Docker: one per host).
 *     Defaults to the host name plus a random suffix
 * @param leaseTtl a table's lease runs out this long after its last renewal
 * @param renewInterval how often leases are renewed and free tables claimed
 * @param maxTables most tables this server runs at once
 * @param autoClaim whether to claim free tables and rebalance by itself (tests turn it off and
 *     open tables themselves)
 * @param rebalanceInterval how often this server checks whether it runs more than its share of
 *     the tables, and hands some off if so
 * @param rebalanceMaxMoves most tables handed off in one rebalancing round
 * @param shutdownWait on a graceful shutdown, how long to wait for running hands to finish before
 *     handing their tables over mid-hand (keep it under the container's stop timeout)
 */
@ConfigurationProperties("app.cluster")
public record ClusterProperties(
        String nodeId, Duration leaseTtl, Duration renewInterval, Integer maxTables, Boolean autoClaim,
        Duration rebalanceInterval, Integer rebalanceMaxMoves, Duration shutdownWait) {

    /** A server is "above its share" only when it runs more than this much over the average. */
    public static final double REBALANCE_THRESHOLD = 0.10;

    public ClusterProperties(String nodeId, Duration leaseTtl, Duration renewInterval, Integer maxTables,
                             Boolean autoClaim) {
        this(nodeId, leaseTtl, renewInterval, maxTables, autoClaim, null, null, null);
    }

    @ConstructorBinding
    public ClusterProperties {
        nodeId = nodeId == null || nodeId.isBlank() ? defaultNodeId() : nodeId.trim();
        leaseTtl = leaseTtl == null ? Duration.ofSeconds(10) : leaseTtl;
        renewInterval = renewInterval == null ? Duration.ofSeconds(3) : renewInterval;
        maxTables = maxTables == null ? 100 : maxTables;
        autoClaim = autoClaim == null || autoClaim;
        rebalanceInterval = rebalanceInterval == null ? Duration.ofSeconds(30) : rebalanceInterval;
        rebalanceMaxMoves = rebalanceMaxMoves == null ? 5 : rebalanceMaxMoves;
        shutdownWait = shutdownWait == null ? Duration.ofSeconds(25) : shutdownWait;
        if (!renewInterval.multipliedBy(2).minus(leaseTtl).isNegative()) {
            throw new IllegalArgumentException("app.cluster.renew-interval must be under half of lease-ttl");
        }
    }

    private static String defaultNodeId() {
        String host = System.getenv().getOrDefault("HOSTNAME", "node");
        return host + "-" + UUID.randomUUID().toString().substring(0, 6);
    }
}
