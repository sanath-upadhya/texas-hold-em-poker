package com.poker.holdem.table;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.table.PublicTableProperties.Level;
import com.poker.holdem.table.PublicTableProperties.Speed;
import java.time.Duration;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The public stake levels as players see them, and finding a seat at one. */
@Service
public class PublicTables {

    private static final Logger log = LoggerFactory.getLogger(PublicTables.class);

    private final PublicTableProperties props;
    private final TableService tables;
    private final TableManager manager;
    private final JdbcClient jdbc;
    /** How long "play" waits for a server to start a table it just opened. */
    private final Duration startWait;

    @org.springframework.beans.factory.annotation.Autowired
    public PublicTables(PublicTableProperties props, TableService tables, TableManager manager, JdbcClient jdbc) {
        this(props, tables, manager, jdbc, Duration.ofSeconds(8));
    }

    PublicTables(PublicTableProperties props, TableService tables, TableManager manager, JdbcClient jdbc,
                 Duration startWait) {
        this.props = props;
        this.tables = tables;
        this.manager = manager;
        this.jdbc = jdbc;
        this.startWait = startWait;
    }

    /** A stake level with its open tables. */
    public record LevelSummary(Level level, List<TableService.TableSummary> tables) {}

    /** The clock speeds, the default first. */
    public List<Speed> speeds() {
        return props.speeds();
    }

    /** Every stake level, in configuration order, with its open tables at every speed (oldest first). */
    public List<LevelSummary> levels() {
        List<TableService.TableSummary> open = tables.listTables();
        return props.levels().stream()
                .map(level -> new LevelSummary(level, open.stream()
                        .filter(t -> level.id().equals(t.info().getStakeLevel()))
                        .sorted(java.util.Comparator.comparing(t -> t.info().getId()))
                        .toList()))
                .toList();
    }

    /**
     * A table at the level and speed for this player: the one they already sit at, else the
     * busiest table that a server runs and that has a free seat, else a new table (once a server
     * runs it).
     *
     * @param speedId the clock speed, or null for the default one
     * @throws NoSuchElementException for an unknown level or speed
     * @throws IllegalActionException if every table is full and the level can't have more
     */
    public long tableFor(String levelId, String speedId, UUID userId) {
        Level level = props.levels().stream().filter(l -> l.id().equals(levelId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("No stake level " + levelId));
        Speed speed = speedId == null ? props.defaultSpeed() : props.speed(speedId)
                .orElseThrow(() -> new NoSuchElementException("No table speed " + speedId));
        Optional<Long> seated = jdbc.sql("""
                SELECT t.id FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
                WHERE s.user_id = :u AND t.status = 'OPEN' AND t.stake_level = :level AND t.speed = :speed
                ORDER BY t.id LIMIT 1
                """).param("u", userId).param("level", levelId).param("speed", speed.id()).query(Long.class).optional();
        if (seated.isPresent()) {
            return seated.get();
        }
        Optional<Long> free = jdbc.sql("""
                SELECT t.id FROM poker_tables t
                LEFT JOIN table_leases l ON l.table_id = t.id AND l.owner_node IS NOT NULL AND l.expires_at > now()
                CROSS JOIN LATERAL (SELECT count(*) AS seated FROM table_seats s WHERE s.table_id = t.id) c
                WHERE t.status = 'OPEN' AND t.stake_level = :level AND t.speed = :speed AND c.seated < t.max_seats
                ORDER BY (l.table_id IS NULL), c.seated DESC, t.id
                LIMIT 1
                """).param("level", levelId).param("speed", speed.id()).query(Long.class).optional();
        if (free.isPresent()) {
            return free.get();
        }
        int open = manager.load(levelId, speed.id()).size();
        if (open >= level.maxTables()) {
            throw new IllegalActionException("Every table at these stakes is full. Try again soon.");
        }
        long id = manager.open(level, speed);
        log.info("Public table opened for a player: table={} level={} speed={}", id, levelId, speed.id());
        awaitStarted(id);
        return id;
    }

    /** True if the user sits at the table. */
    public boolean seatedAt(long tableId, UUID userId) {
        return jdbc.sql("SELECT 1 FROM table_seats WHERE table_id = :t AND user_id = :u")
                .param("t", tableId).param("u", userId).query(Integer.class).optional().isPresent();
    }

    /** The table's free seat numbers, lowest first. */
    public List<Integer> freeSeats(long tableId) {
        int seats = jdbc.sql("SELECT max_seats FROM poker_tables WHERE id = :t").param("t", tableId)
                .query(Integer.class).single();
        List<Integer> taken = jdbc.sql("SELECT seat_index FROM table_seats WHERE table_id = :t")
                .param("t", tableId).query(Integer.class).list();
        return java.util.stream.IntStream.range(0, seats).boxed().filter(i -> !taken.contains(i)).toList();
    }

    /**
     * What Play buys in with at the level: the level's maximum buy-in, or the whole balance when
     * that is less.
     *
     * @throws NoSuchElementException for an unknown level
     * @throws IllegalActionException if the balance doesn't cover the minimum buy-in
     */
    public long buyIn(String levelId, UUID userId) {
        Level level = props.levels().stream().filter(l -> l.id().equals(levelId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("No stake level " + levelId));
        long balance = jdbc.sql("SELECT chip_balance FROM users WHERE id = :u").param("u", userId)
                .query(Long.class).single();
        if (balance < level.minBuyIn()) {
            throw new IllegalActionException("You need at least " + level.minBuyIn()
                    + " chips to play at these stakes. Your balance is " + balance + ".");
        }
        return Math.min(level.maxBuyIn(), balance);
    }

    private void awaitStarted(long tableId) {
        long until = System.nanoTime() + startWait.toNanos();
        while (System.nanoTime() < until) {
            boolean running = jdbc.sql("""
                    SELECT 1 FROM table_leases WHERE table_id = :t AND owner_node IS NOT NULL AND expires_at > now()
                    """).param("t", tableId).query(Integer.class).optional().isPresent();
            if (running) {
                return;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
