package com.poker.holdem.table;

import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How this server shares tables with the others, under {@code app.cluster}.
 *
 * @param nodeId this server's name; must be unique among running servers (Docker: one per host).
 *     Defaults to the host name plus a random suffix
 * @param leaseTtl a table's lease runs out this long after its last renewal
 * @param renewInterval how often leases are renewed and free tables claimed
 * @param maxTables most tables this server runs at once
 * @param autoClaim whether to claim free tables by itself (tests turn it off and open tables
 *     themselves)
 */
@ConfigurationProperties("app.cluster")
public record ClusterProperties(
        String nodeId, Duration leaseTtl, Duration renewInterval, Integer maxTables, Boolean autoClaim) {

    public ClusterProperties {
        nodeId = nodeId == null || nodeId.isBlank() ? defaultNodeId() : nodeId.trim();
        leaseTtl = leaseTtl == null ? Duration.ofSeconds(10) : leaseTtl;
        renewInterval = renewInterval == null ? Duration.ofSeconds(3) : renewInterval;
        maxTables = maxTables == null ? 100 : maxTables;
        autoClaim = autoClaim == null || autoClaim;
        if (!renewInterval.multipliedBy(2).minus(leaseTtl).isNegative()) {
            throw new IllegalArgumentException("app.cluster.renew-interval must be under half of lease-ttl");
        }
    }

    private static String defaultNodeId() {
        String host = System.getenv().getOrDefault("HOSTNAME", "node");
        return host + "-" + UUID.randomUUID().toString().substring(0, 6);
    }
}
