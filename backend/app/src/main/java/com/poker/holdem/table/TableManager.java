package com.poker.holdem.table;

import com.poker.holdem.table.PublicTableProperties.Level;
import com.poker.holdem.table.PublicTableProperties.Speed;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps the public tables: for each stake level in {@code app.public-tables.levels} and each clock
 * speed in {@code app.public-tables.speeds} (counted separately), at least
 * {@code min-tables} open, another one opened when every table at the level is full or has one
 * free seat left (up to {@code max-tables}), and extra tables closed once they have been empty
 * for {@code empty-close-after}.
 *
 * <p>One server at a time does this (the {@code table-manager} row in {@code cluster_roles},
 * held like a table lease). It only changes {@code poker_tables}: servers claim new tables like
 * any free table ({@link TableClaimer}), and the server running a table that was closed stops it.
 */
@Component
public class TableManager {

    static final String ROLE = "table-manager";

    private static final Logger log = LoggerFactory.getLogger(TableManager.class);

    /** One open table at a level as the manager sees it. */
    record TableLoad(long id, int seats, int seated, boolean idle) {

        int freeSeats() {
            return seats - seated;
        }
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final PublicTableProperties props;
    private final PrivateTableProperties privateProps;
    private final String nodeId;
    private final long roleTtlMillis;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("table-manager").daemon().factory());
    private volatile boolean leading;

    public TableManager(JdbcClient jdbc, TransactionTemplate tx, PublicTableProperties props, ClusterProperties cluster) {
        this(jdbc, tx, props, PrivateTableProperties.defaults(), cluster);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public TableManager(JdbcClient jdbc, TransactionTemplate tx, PublicTableProperties props,
                        PrivateTableProperties privateProps, ClusterProperties cluster) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.props = props;
        this.privateProps = privateProps;
        this.nodeId = cluster.nodeId();
        // Long enough that the holder renews it a few times before it could run out.
        this.roleTtlMillis = Math.max(cluster.leaseTtl().toMillis(), props.interval().multipliedBy(3).toMillis());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!props.enabled()) {
            return;
        }
        long every = props.interval().toMillis();
        scheduler.scheduleWithFixedDelay(this::tick, 0, every, TimeUnit.MILLISECONDS);
    }

    /** One round: if this server holds (or can take) the role, keep the tables. Never throws. */
    void tick() {
        try {
            boolean lead = claimRole();
            if (lead != leading) {
                leading = lead;
                log.info(lead ? "Table manager role taken: node={}" : "Table manager role lost: node={}", nodeId);
            }
            if (lead) {
                manage();
            }
        } catch (RuntimeException e) {
            log.warn("Table manager round failed: node={} error={}", nodeId, e.toString());
        }
    }

    /** Takes or renews the role. True if this server holds it now. */
    boolean claimRole() {
        jdbc.sql("INSERT INTO cluster_roles (role) VALUES (:r) ON CONFLICT DO NOTHING").param("r", ROLE).update();
        return jdbc.sql("""
                UPDATE cluster_roles SET owner_node = :node, expires_at = now() + :ttl * interval '1 millisecond'
                WHERE role = :r AND (owner_node = :node OR owner_node IS NULL OR expires_at < now())
                """)
                .param("node", nodeId).param("ttl", roleTtlMillis).param("r", ROLE).update() == 1;
    }

    /** One pass over every level, then the private tables. */
    void manage() {
        markEmptyTables();
        closeIdlePrivateTables();
        for (Level level : props.levels()) {
            for (Speed speed : props.speeds()) {
                manage(level, speed);
            }
        }
    }

    private void manage(Level level, Speed speed) {
        List<TableLoad> tables = load(level.id(), speed.id());
        if (tables.size() < level.minTables()) {
            for (int i = tables.size(); i < level.minTables(); i++) {
                open(level, speed);
            }
            return;
        }
        if (tables.size() < level.maxTables() && tables.stream().allMatch(t -> t.freeSeats() <= 1)) {
            open(level, speed);
            return;
        }
        closeIdleTables(level, speed, tables);
    }

    /**
     * Closes extra tables that have been empty long enough, newest first, keeping the level's
     * minimum and always at least one table with two free seats (else the next round would open
     * a table again).
     */
    private void closeIdleTables(Level level, Speed speed, List<TableLoad> tables) {
        List<TableLoad> remaining = new ArrayList<>(tables);
        for (TableLoad table : tables.reversed()) {
            if (remaining.size() <= level.minTables()) {
                return;
            }
            if (!table.idle()) {
                continue;
            }
            boolean roomElsewhere = remaining.stream().anyMatch(t -> t.id() != table.id() && t.freeSeats() >= 2);
            if (roomElsewhere && close(table.id())) {
                remaining.remove(table);
                log.info("Public table closed: table={} level={} speed={} reason=empty", table.id(), level.id(),
                        speed.id());
            }
        }
    }

    /** Closes private tables nobody has sat at for {@code app.private-tables.empty-close-after}. */
    void closeIdlePrivateTables() {
        List<Long> idle = jdbc.sql("""
                SELECT id FROM poker_tables
                WHERE status = 'OPEN' AND host_user_id IS NOT NULL
                  AND empty_since <= now() - :after * interval '1 millisecond'
                ORDER BY id
                """).param("after", privateProps.emptyCloseAfter().toMillis()).query(Long.class).list();
        for (long id : idle) {
            if (close(id)) {
                log.info("Private table closed: table={} reason=empty", id);
            }
        }
    }

    /** Records when each managed or private table became empty (and forgets it once someone sits). */
    private void markEmptyTables() {
        jdbc.sql("""
                UPDATE poker_tables t SET empty_since = CASE
                    WHEN EXISTS (SELECT 1 FROM table_seats s WHERE s.table_id = t.id) THEN NULL
                    ELSE coalesce(t.empty_since, now()) END
                WHERE t.status = 'OPEN' AND (t.stake_level IS NOT NULL OR t.host_user_id IS NOT NULL)
                """).update();
    }

    /** The open tables at the level and speed, oldest first. */
    List<TableLoad> load(String levelId, String speedId) {
        return jdbc.sql("""
                SELECT t.id, t.max_seats,
                       (SELECT count(*) FROM table_seats s WHERE s.table_id = t.id) AS seated,
                       (t.empty_since IS NOT NULL AND t.empty_since <= now() - :after * interval '1 millisecond') AS idle
                FROM poker_tables t
                WHERE t.status = 'OPEN' AND t.stake_level = :level AND t.speed = :speed
                ORDER BY t.id
                """)
                .param("level", levelId).param("speed", speedId).param("after", props.emptyCloseAfter().toMillis())
                .query((rs, i) -> new TableLoad(rs.getLong("id"), rs.getInt("max_seats"), rs.getInt("seated"),
                        rs.getBoolean("idle")))
                .list();
    }

    /**
     * Adds a table at the level and speed; a server claims it on its next round. Tables at the
     * default speed are named after the level ("Main Street", "Main Street 2"), others also after
     * the speed ("Main Street Turbo", "Main Street Turbo 2").
     */
    long open(Level level, Speed speed) {
        int number = jdbc.sql("SELECT count(*) FROM poker_tables WHERE stake_level = :level AND speed = :speed")
                .param("level", level.id()).param("speed", speed.id()).query(Integer.class).single() + 1;
        String base = speed.equals(props.defaultSpeed()) ? level.name() : level.name() + " " + speed.name();
        String name = number == 1 ? base : base + " " + number;
        long id = jdbc.sql("""
                INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, ante, min_buy_in, max_buy_in,
                                          stake_level, speed, action_timeout_ms, time_bank_ms)
                VALUES (:name, :seats, :sb, :bb, :ante, :minBuyIn, :maxBuyIn, :level, :speed, :action, :bank)
                RETURNING id
                """)
                .param("speed", speed.id())
                .param("action", speed.actionTimeout() == null ? null : speed.actionTimeout().toMillis(), java.sql.Types.BIGINT)
                .param("bank", speed.timeBank() == null ? null : speed.timeBank().toMillis(), java.sql.Types.BIGINT)
                .param("name", name).param("seats", level.seats()).param("sb", level.smallBlind())
                .param("bb", level.bigBlind()).param("ante", level.ante()).param("minBuyIn", level.minBuyIn())
                .param("maxBuyIn", level.maxBuyIn()).param("level", level.id())
                .query(Long.class).single();
        log.info("Public table opened: table={} level={} speed={} name=\"{}\" blinds={}/{}", id, level.id(),
                speed.id(), name, level.smallBlind(), level.bigBlind());
        return id;
    }

    /**
     * Closes the table if nobody sits there. Locks the table row first, so it can't race a buy-in
     * (which reads the row with a share lock, see {@link TableService#sitDown}).
     */
    boolean close(long tableId) {
        Boolean closed = tx.execute(status -> {
            jdbc.sql("SELECT id FROM poker_tables WHERE id = :t FOR UPDATE").param("t", tableId).query(Long.class).single();
            long seated = jdbc.sql("SELECT count(*) FROM table_seats WHERE table_id = :t").param("t", tableId)
                    .query(Long.class).single();
            if (seated > 0) {
                return false;
            }
            return jdbc.sql("UPDATE poker_tables SET status = 'CLOSED', empty_since = NULL WHERE id = :t AND status = 'OPEN'")
                    .param("t", tableId).update() == 1;
        });
        return Boolean.TRUE.equals(closed);
    }

    /** Lets another server take the role at once. */
    @EventListener(ContextClosedEvent.class)
    public void shutdown() {
        scheduler.shutdownNow();
        if (leading) {
            leading = false;
            try {
                jdbc.sql("UPDATE cluster_roles SET owner_node = NULL, expires_at = now() WHERE role = :r AND owner_node = :node")
                        .param("r", ROLE).param("node", nodeId).update();
                log.info("Table manager role released: node={}", nodeId);
            } catch (RuntimeException e) {
                log.debug("Could not release the table manager role: node={} error={}", nodeId, e.toString());
            }
        }
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }
}
