package com.poker.holdem.table;

import com.poker.holdem.metrics.AppMetrics;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The {@code table_leases} of this server: which tables it owns and with which epoch.
 *
 * <p>Lease times use the database clock ({@code now()}), the one clock every server shares.
 * {@link #fence} runs inside each transaction that writes a table's state and locks the lease row
 * for that transaction: a server that claims the table meanwhile waits for the write to commit,
 * and once it has claimed it the old owner's next write finds a different epoch and fails.
 */
public class TableLeases {

    private static final Logger log = LoggerFactory.getLogger(TableLeases.class);

    private final JdbcClient jdbc;
    private final String nodeId;
    private final long ttlMillis;
    /** Table id to the epoch this server claimed it with. */
    private final Map<Long, Long> owned = new ConcurrentHashMap<>();
    private final List<LongConsumer> lostListeners = new CopyOnWriteArrayList<>();

    public TableLeases(JdbcClient jdbc, ClusterProperties props) {
        this.jdbc = jdbc;
        this.nodeId = props.nodeId();
        this.ttlMillis = props.leaseTtl().toMillis();
    }

    public String nodeId() {
        return nodeId;
    }

    /** Called (on another thread) with each table this server found it no longer owns. */
    public void onLost(LongConsumer listener) {
        lostListeners.add(listener);
    }

    public boolean owns(long tableId) {
        return owned.containsKey(tableId);
    }

    public Optional<Long> epoch(long tableId) {
        return Optional.ofNullable(owned.get(tableId));
    }

    /**
     * Takes the table if its lease is free or has run out, bumping the epoch. Empty if another
     * server holds it. Returns the current epoch if this server already owns it.
     */
    public Optional<Long> claim(long tableId) {
        Long mine = owned.get(tableId);
        if (mine != null) {
            return Optional.of(mine);
        }
        jdbc.sql("INSERT INTO table_leases (table_id) VALUES (:t) ON CONFLICT DO NOTHING")
                .param("t", tableId).update();
        Optional<Long> epoch = jdbc.sql("""
                UPDATE table_leases
                SET owner_node = :node, epoch = epoch + 1,
                    expires_at = now() + :ttl * interval '1 millisecond'
                WHERE table_id = :t AND (owner_node IS NULL OR expires_at < now())
                RETURNING epoch
                """)
                .param("node", nodeId).param("ttl", ttlMillis).param("t", tableId)
                .query(Long.class).optional();
        epoch.ifPresent(e -> {
            owned.put(tableId, e);
            log.info("Table lease claimed: table={} node={} epoch={}", tableId, nodeId, e);
            AppMetrics.leaseClaimed();
        });
        return epoch;
    }

    /** Gives the table up at once, so another server can claim it without waiting. */
    public void release(long tableId) {
        Long epoch = owned.remove(tableId);
        if (epoch == null) {
            return;
        }
        jdbc.sql("""
                UPDATE table_leases SET owner_node = NULL, expires_at = now()
                WHERE table_id = :t AND owner_node = :node AND epoch = :epoch
                """)
                .param("t", tableId).param("node", nodeId).param("epoch", epoch).update();
        log.info("Table lease released: table={} node={} epoch={}", tableId, nodeId, epoch);
    }

    /**
     * Extends every lease this server holds. Returns the tables it turned out to have lost (and
     * forgets them); their listeners are told too.
     */
    public Set<Long> renew() {
        if (owned.isEmpty()) {
            return Set.of();
        }
        List<Long> ids = new ArrayList<>();
        List<Long> epochs = new ArrayList<>();
        owned.forEach((id, epoch) -> {
            ids.add(id);
            epochs.add(epoch);
        });
        Set<Long> renewed = new HashSet<>(jdbc.sql("""
                UPDATE table_leases l
                SET expires_at = now() + :ttl * interval '1 millisecond'
                FROM unnest(CAST(:ids AS bigint[]), CAST(:epochs AS bigint[])) AS mine(table_id, epoch)
                WHERE l.table_id = mine.table_id AND l.epoch = mine.epoch AND l.owner_node = :node
                RETURNING l.table_id
                """)
                .param("ttl", ttlMillis)
                .param("ids", ids.toArray(Long[]::new))
                .param("epochs", epochs.toArray(Long[]::new))
                .param("node", nodeId)
                .query(Long.class).list());
        Set<Long> lost = new HashSet<>(ids);
        lost.removeAll(renewed);
        lost.forEach(this::lost);
        return lost;
    }

    /** Those of {@code tableIds} that are no longer open (closed by the table manager). */
    public List<Long> closedAmong(java.util.Collection<Long> tableIds) {
        if (tableIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT id FROM poker_tables WHERE status <> 'OPEN' AND id = ANY(CAST(:ids AS bigint[]))")
                .param("ids", tableIds.toArray(Long[]::new)).query(Long.class).list();
    }

    /** The server whose lease on the table is current, if any. */
    public Optional<String> ownerOf(long tableId) {
        return jdbc.sql("""
                SELECT owner_node FROM table_leases
                WHERE table_id = :t AND owner_node IS NOT NULL AND expires_at > now()
                """)
                .param("t", tableId).query(String.class).optional();
    }

    /** Open tables whose lease is free or has run out, at most {@code limit}, lowest id first. */
    public List<Long> claimable(int limit) {
        return claimable(limit, java.time.Duration.ZERO);
    }

    /**
     * Like {@link #claimable(int)}, but only tables that have been free for at least
     * {@code freeFor} (nobody else took them meanwhile).
     */
    public List<Long> claimable(int limit, java.time.Duration freeFor) {
        if (limit <= 0) {
            return List.of();
        }
        jdbc.sql("""
                INSERT INTO table_leases (table_id)
                SELECT id FROM poker_tables WHERE status = 'OPEN'
                ON CONFLICT DO NOTHING
                """).update();
        return jdbc.sql("""
                SELECT l.table_id FROM table_leases l JOIN poker_tables t ON t.id = l.table_id
                WHERE t.status = 'OPEN' AND (l.owner_node IS NULL OR l.expires_at < now())
                  AND l.expires_at <= now() - :freeFor * interval '1 millisecond'
                ORDER BY l.table_id LIMIT :limit
                """)
                .param("limit", limit).param("freeFor", freeFor.toMillis()).query(Long.class).list();
    }

    /**
     * Must run inside the transaction that writes the table's state. Throws
     * {@link LeaseLostException} (rolling the transaction back) if this server no longer owns
     * the table with the epoch it claimed.
     */
    public void fence(long tableId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("fence() needs a transaction");
        }
        Long epoch = owned.get(tableId);
        boolean held = epoch != null && jdbc.sql("""
                SELECT 1 FROM table_leases
                WHERE table_id = :t AND owner_node = :node AND epoch = :epoch
                FOR SHARE
                """)
                .param("t", tableId).param("node", nodeId).param("epoch", epoch)
                .query(Integer.class).optional().isPresent();
        if (!held) {
            if (epoch != null) {
                lost(tableId);
            }
            throw new LeaseLostException(tableId);
        }
    }

    /**
     * At startup: leases still held under this node id belong to an earlier run of this server
     * that has stopped, so let them go now instead of waiting for them to run out.
     */
    public int releaseLeftovers() {
        int released = jdbc.sql("""
                UPDATE table_leases SET owner_node = NULL, expires_at = now() WHERE owner_node = :node
                """).param("node", nodeId).update();
        if (released > 0) {
            log.info("Leftover table leases released: node={} count={}", nodeId, released);
        }
        return released;
    }

    /** Records that this server is alive, how many tables it runs and how many it may run. */
    public void heartbeat(int tableCount, int maxTables) {
        jdbc.sql("""
                INSERT INTO server_nodes (node_id, table_count, max_tables) VALUES (:node, :count, :max)
                ON CONFLICT (node_id) DO UPDATE SET last_seen = now(), table_count = :count, max_tables = :max
                """)
                .param("node", nodeId).param("count", tableCount).param("max", maxTables).update();
    }

    /**
     * The tables and the servers sharing them.
     *
     * @param servers live servers that take tables (heartbeat within the lease ttl, max tables
     *     above 0), this one included once it has sent a heartbeat
     * @param openTables tables that should be running somewhere
     */
    public record Cluster(int servers, int openTables) {

        /** Each server's fair share of the tables: the open tables spread evenly, rounded up. */
        public int fairShare() {
            return servers == 0 ? openTables : (openTables + servers - 1) / servers;
        }
    }

    public Cluster cluster() {
        int servers = jdbc.sql("""
                SELECT count(*) FROM server_nodes
                WHERE last_seen > now() - :ttl * interval '1 millisecond' AND max_tables > 0
                """)
                .param("ttl", ttlMillis).query(Integer.class).single();
        int open = jdbc.sql("SELECT count(*) FROM poker_tables WHERE status = 'OPEN'")
                .query(Integer.class).single();
        return new Cluster(servers, open);
    }

    /** Removes this server's heartbeat row (on shutdown). */
    public void leave() {
        jdbc.sql("DELETE FROM server_nodes WHERE node_id = :node").param("node", nodeId).update();
    }

    private void lost(long tableId) {
        if (owned.remove(tableId) == null) {
            return;
        }
        log.warn("Table lease lost: table={} node={}", tableId, nodeId);
        for (LongConsumer listener : lostListeners) {
            Thread.ofVirtual().name("lease-lost-" + tableId).start(() -> listener.accept(tableId));
        }
    }
}
