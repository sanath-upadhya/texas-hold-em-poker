package com.poker.holdem.table;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.table.PublicTableProperties.Level;
import com.poker.holdem.table.practice.PracticeTables;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Private tables: a player (the host) opens a table with blinds from a public stake level, a
 * number of seats and a clock speed, and invites friends with a link holding the table's invite
 * code. Anyone who opens the link joins the table's members, and only members can see the table
 * or sit there ({@link #allows}). A new code stops the old link working; members stay.
 *
 * <p>Once open, a private table runs like any other: claimed by a server ({@link TableClaimer}),
 * with buy-ins from the chip balance. It closes after {@code app.private-tables.empty-close-after}
 * with nobody seated ({@link TableManager}), or when the host closes it: the running hand plays
 * out, then everyone is cashed out ({@link TableService#closeAfterHand}). Each host has at most
 * one open private table.
 */
@Service
public class PrivateTables implements TableAccess {

    private static final Logger log = LoggerFactory.getLogger(PrivateTables.class);

    /** Invite codes: no 0/O, 1/I/L, so they read back unambiguously. */
    static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 6;

    /** A private table as its members see it. */
    public record PrivateTable(long id, String name, UUID hostId, String hostName, Avatar hostAvatar,
                               boolean hostDeleted, String inviteCode, long smallBlind, long bigBlind, long ante,
                               long minBuyIn, long maxBuyIn, int maxSeats, int players, String speed,
                               boolean closing) {

        public boolean hostedBy(UUID userId) {
            return hostId.equals(userId);
        }
    }

    private static final String SELECT = """
            SELECT t.id, t.name, t.host_user_id, u.username AS host_name, u.avatar AS host_avatar,
                   u.deleted_at IS NOT NULL AS host_deleted, t.invite_code, t.small_blind, t.big_blind, t.ante,
                   t.min_buy_in, t.max_buy_in, t.max_seats, t.speed, t.close_requested_at IS NOT NULL AS closing,
                   (SELECT count(*) FROM table_seats s WHERE s.table_id = t.id) AS players
            FROM poker_tables t JOIN users u ON u.id = t.host_user_id
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final PrivateTableProperties props;
    private final PublicTableProperties publicTables;
    private final PracticeTables practice;
    private final TableService tables;
    private final TableManager manager;
    private final SecureRandom random = new SecureRandom();
    /** Whether each table is private; it never changes once the table exists. */
    private final Map<Long, Boolean> privateTables = new ConcurrentHashMap<>();

    public PrivateTables(JdbcClient jdbc, TransactionTemplate tx, PrivateTableProperties props,
                         PublicTableProperties publicTables, PracticeTables practice, TableService tables,
                         TableManager manager) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.props = props;
        this.publicTables = publicTables;
        this.practice = practice;
        this.tables = tables;
        this.manager = manager;
    }

    public PrivateTableProperties properties() {
        return props;
    }

    /** The blinds a private table can have: those of the public stake levels. */
    public List<Level> blinds() {
        return publicTables.levels();
    }

    /** Normal and Turbo as on public tables, then Relaxed (no clock). */
    public List<PracticeTables.Speed> speeds() {
        return practice.speeds();
    }

    /**
     * Opens a private table hosted by the user, with the user as its first member, and starts it
     * on this server (another server takes it over if this one can't).
     *
     * @return the new table's id
     * @throws NoSuchElementException for an unknown stake level or speed
     * @throws io.github.sanathupadhya.webbasics.InvalidFieldException for a seat count out of range
     * @throws IllegalActionException if the user already hosts an open private table
     */
    public long create(UUID hostId, String name, String levelId, int seats, String speedId) {
        Level level = blinds().stream().filter(l -> l.id().equals(levelId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("No stake level " + levelId));
        PracticeTables.Speed speed = speeds().stream().filter(s -> s.id().equals(speedId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("No table speed " + speedId));
        if (seats < props.minSeats() || seats > props.maxSeats()) {
            throw new io.github.sanathupadhya.webbasics.InvalidFieldException("seats",
                    "Pick " + props.minSeats() + " to " + props.maxSeats() + " seats");
        }
        String tableName = name.strip();
        long id = tx.execute(status -> {
            // One open private table per host; the lock makes two quick creates wait for each other.
            jdbc.sql("SELECT id FROM users WHERE id = :u FOR UPDATE").param("u", hostId).query(UUID.class).single();
            Optional<Long> open = hostedBy(hostId);
            if (open.isPresent()) {
                throw new IllegalActionException("You already have a private table open. Close it to open another.");
            }
            long tableId = jdbc.sql("""
                    INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, ante, min_buy_in, max_buy_in,
                                              speed, action_timeout_ms, time_bank_ms, host_user_id)
                    VALUES (:name, :seats, :sb, :bb, :ante, :minBuyIn, :maxBuyIn, :speed, :action, :bank, :host)
                    RETURNING id
                    """)
                    .param("name", tableName).param("seats", seats).param("sb", level.smallBlind())
                    .param("bb", level.bigBlind()).param("ante", level.ante()).param("minBuyIn", level.minBuyIn())
                    .param("maxBuyIn", level.maxBuyIn()).param("speed", speed.id())
                    .param("action", speed.clock().actionTimeout().toMillis())
                    .param("bank", speed.clock().timeBank().toMillis()).param("host", hostId)
                    .query(Long.class).single();
            setNewCode(tableId);
            jdbc.sql("INSERT INTO private_table_members (table_id, user_id) VALUES (:t, :u)")
                    .param("t", tableId).param("u", hostId).update();
            return tableId;
        });
        privateTables.put(id, true);
        log.info("Private table opened: table={} host={} level={} seats={} speed={}", id, hostId, levelId, seats,
                speed.id());
        try {
            tables.open(id);
        } catch (RuntimeException e) {
            // Another server claims it on its next round.
            log.info("Private table left for another server: table={} reason={}", id, e.toString());
        }
        return id;
    }

    /** The user's open private table as host, if any. */
    public Optional<Long> hostedBy(UUID hostId) {
        return jdbc.sql("SELECT id FROM poker_tables WHERE host_user_id = :u AND status = 'OPEN' LIMIT 1")
                .param("u", hostId).query(Long.class).optional();
    }

    /** The open private tables the user is a member of: the one they host first, then newest joined. */
    public List<PrivateTable> mine(UUID userId) {
        return jdbc.sql(SELECT + """
                JOIN private_table_members m ON m.table_id = t.id AND m.user_id = :u
                WHERE t.status = 'OPEN'
                ORDER BY (t.host_user_id = :u) DESC, m.joined_at DESC, t.id DESC
                """).param("u", userId).query(PrivateTables::row).list();
    }

    /** Ids of the open private tables the user is a member of. */
    public Set<Long> memberTableIds(UUID userId) {
        return Set.copyOf(jdbc.sql("""
                SELECT m.table_id FROM private_table_members m JOIN poker_tables t ON t.id = m.table_id
                WHERE m.user_id = :u AND t.status = 'OPEN'
                """).param("u", userId).query(Long.class).list());
    }

    /**
     * An open private table the user is a member of.
     *
     * @throws NoSuchElementException if there is none (also when the user isn't a member)
     */
    public PrivateTable get(long tableId, UUID userId) {
        return jdbc.sql(SELECT + """
                JOIN private_table_members m ON m.table_id = t.id AND m.user_id = :u
                WHERE t.id = :t AND t.status = 'OPEN'
                """).param("t", tableId).param("u", userId).query(PrivateTables::row).optional()
                .orElseThrow(() -> new NoSuchElementException("No private table " + tableId));
    }

    /** The open private table with this id, whoever asks. */
    Optional<PrivateTable> find(long tableId) {
        return jdbc.sql(SELECT + "WHERE t.id = :t AND t.status = 'OPEN'").param("t", tableId)
                .query(PrivateTables::row).optional();
    }

    /** Makes the user a member of the table (once is enough). */
    void addMember(long tableId, UUID userId) {
        int added = jdbc.sql("""
                INSERT INTO private_table_members (table_id, user_id) VALUES (:t, :u) ON CONFLICT DO NOTHING
                """).param("t", tableId).param("u", userId).update();
        if (added == 1) {
            log.info("Private table joined: table={} user={}", tableId, userId);
        }
    }

    /**
     * The open private table with this invite code (any letter case).
     *
     * @throws NoSuchElementException if the code is unknown, replaced by a newer one, or its table closed
     */
    public PrivateTable byCode(String code) {
        return jdbc.sql(SELECT + "WHERE t.invite_code = :c AND t.status = 'OPEN'")
                .param("c", normalize(code)).query(PrivateTables::row).optional()
                .orElseThrow(() -> new NoSuchElementException("This invite doesn't work anymore"));
    }

    /** True if the user is a member of the private table. */
    public boolean isMember(long tableId, UUID userId) {
        return jdbc.sql("SELECT 1 FROM private_table_members WHERE table_id = :t AND user_id = :u")
                .param("t", tableId).param("u", userId).query(Integer.class).optional().isPresent();
    }

    /**
     * Makes the user a member of the table with this invite code (once is enough; joining again
     * changes nothing).
     *
     * @throws NoSuchElementException if the code doesn't work (see {@link #byCode})
     * @throws IllegalActionException if the host is closing the table
     */
    public PrivateTable join(String code, UUID userId) {
        PrivateTable table = byCode(code);
        if (table.closing()) {
            throw new IllegalActionException("This table is closing");
        }
        addMember(table.id(), userId);
        return get(table.id(), userId);
    }

    /**
     * The host gives the table a new invite code: the old link stops working, members stay.
     *
     * @throws NoSuchElementException if the user isn't a member of the open table
     * @throws IllegalActionException if the user isn't its host
     */
    public PrivateTable newCode(long tableId, UUID userId) {
        PrivateTable table = get(tableId, userId);
        requireHost(table, userId);
        tx.executeWithoutResult(status -> setNewCode(tableId));
        log.info("Private table invite renewed: table={}", tableId);
        return get(tableId, userId);
    }

    /**
     * The host closes the table: at once if nobody sits there, else once the running hand ends,
     * when everyone's stack goes back to their balance. No one can sit down meanwhile.
     *
     * @throws NoSuchElementException if the user isn't a member of the open table
     * @throws IllegalActionException if the user isn't its host
     */
    public void close(long tableId, UUID userId) {
        PrivateTable table = get(tableId, userId);
        requireHost(table, userId);
        jdbc.sql("UPDATE poker_tables SET close_requested_at = now() WHERE id = :t AND close_requested_at IS NULL")
                .param("t", tableId).update();
        if (manager.close(tableId)) {
            log.info("Private table closed: table={} reason=host", tableId);
        } else {
            log.info("Private table closing after the hand: table={} reason=host", tableId);
        }
    }

    /** Of {@code tableIds}, the open ones whose host asked to close them. */
    public List<Long> closingAmong(Collection<Long> tableIds) {
        if (tableIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT id FROM poker_tables
                WHERE status = 'OPEN' AND close_requested_at IS NOT NULL AND id = ANY(CAST(:ids AS bigint[]))
                """).param("ids", tableIds.toArray(Long[]::new)).query(Long.class).list();
    }

    /** Public tables are open to everyone; a private one only to its members. */
    @Override
    public boolean allows(long tableId, UUID userId) {
        boolean isPrivate = privateTables.computeIfAbsent(tableId, id -> jdbc.sql(
                "SELECT host_user_id IS NOT NULL FROM poker_tables WHERE id = :t")
                .param("t", id).query(Boolean.class).optional().orElse(false));
        return !isPrivate || isMember(tableId, userId);
    }

    static void requireHost(PrivateTable table, UUID userId) {
        if (!table.hostedBy(userId)) {
            throw new IllegalActionException("Only the host can do that");
        }
    }

    /** Gives the table a fresh, unused invite code (in the caller's transaction). */
    private void setNewCode(long tableId) {
        for (int attempt = 0; ; attempt++) {
            String code = randomCode();
            try {
                jdbc.sql("SAVEPOINT invite_code").update();
                jdbc.sql("UPDATE poker_tables SET invite_code = :c WHERE id = :t").param("c", code)
                        .param("t", tableId).update();
                jdbc.sql("RELEASE SAVEPOINT invite_code").update();
                return;
            } catch (DuplicateKeyException e) {
                jdbc.sql("ROLLBACK TO SAVEPOINT invite_code").update();
                if (attempt >= 5) {
                    throw e;
                }
            }
        }
    }

    String randomCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** Codes are read back from links and typed by hand: ignore case, spaces and dashes. */
    static String normalize(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private static PrivateTable row(ResultSet rs, int i) throws SQLException {
        String avatar = rs.getString("host_avatar");
        return new PrivateTable(rs.getLong("id"), rs.getString("name"), rs.getObject("host_user_id", UUID.class),
                rs.getString("host_name"), avatar == null ? null : Avatar.valueOf(avatar),
                rs.getBoolean("host_deleted"), rs.getString("invite_code"), rs.getLong("small_blind"),
                rs.getLong("big_blind"), rs.getLong("ante"), rs.getLong("min_buy_in"), rs.getLong("max_buy_in"),
                rs.getInt("max_seats"), rs.getInt("players"), rs.getString("speed"), rs.getBoolean("closing"));
    }
}
