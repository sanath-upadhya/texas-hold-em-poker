package com.poker.holdem.table;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.friends.Presence;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.table.PrivateTables.PrivateTable;
import io.github.sanathupadhya.friends.FriendStatus;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Invites by username to a private table. The host finds a player ({@link #search}) and invites
 * them ({@link #invite}); the player sees it in the lobby ({@link #received}) and joins
 * ({@link #accept}, which makes them a member) or declines. An invite is to the player, so it
 * still works after the host makes a new link. Unanswered invites lapse after
 * {@code app.private-tables.invite-expiry}, a table has at most
 * {@code app.private-tables.max-waiting-invites} of them, and inviting someone again after they
 * declined (or it lapsed) sends it afresh. Invites end with the table: closing tables don't show.
 */
@Service
public class PrivateTableInvites {

    private static final Logger log = LoggerFactory.getLogger(PrivateTableInvites.class);

    /** Fewest letters to search with, and most players a search returns. */
    public static final int MIN_SEARCH = 2;
    static final int MAX_RESULTS = 8;

    public enum Status { WAITING, JOINED, DECLINED, EXPIRED }

    /** A player a search found, for the host; {@code online} only ever true for the host's friends. */
    public record Player(String username, Avatar avatar, boolean member, boolean invited, boolean online) {}

    /** An invite as the host sees it. */
    public record Sent(long id, String username, Avatar avatar, Status status, Instant sentAt) {}

    /** An invite as the invited player sees it. */
    public record Received(long id, String invitedBy, Avatar invitedByAvatar, boolean inviterDeleted,
                           Instant sentAt, PrivateTable table) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final PrivateTables tables;
    private final PrivateTableProperties props;
    private final Presence presence;

    public PrivateTableInvites(JdbcClient jdbc, TransactionTemplate tx, Clock clock, PrivateTables tables,
                               Presence presence) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
        this.tables = tables;
        this.props = tables.properties();
        this.presence = presence;
    }

    public PrivateTableProperties properties() {
        return props;
    }

    /**
     * Host only: players whose username starts with {@code query} (any case), exact match first,
     * leaving out the host and deleted accounts.
     *
     * @throws InvalidFieldException if the query is shorter than {@link #MIN_SEARCH}
     */
    public List<Player> search(long tableId, UUID hostId, String query) {
        hostTable(tableId, hostId);
        String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (q.length() < MIN_SEARCH) {
            throw new InvalidFieldException("q", "Type at least " + MIN_SEARCH + " letters");
        }
        String like = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return jdbc.sql("""
                SELECT u.username, u.avatar,
                       EXISTS (SELECT 1 FROM private_table_members m
                               WHERE m.table_id = :t AND m.user_id = u.id) AS member,
                       EXISTS (SELECT 1 FROM private_table_invites i
                               WHERE i.table_id = :t AND i.user_id = u.id AND i.declined_at IS NULL
                                 AND i.sent_at > :since) AS invited
                FROM users u
                WHERE lower(u.username) LIKE :like AND u.deleted_at IS NULL AND u.id <> :host
                ORDER BY (lower(u.username) = :q) DESC, length(u.username), lower(u.username)
                LIMIT :limit
                """)
                .param("t", tableId).param("like", like).param("q", q).param("host", hostId)
                .param("since", Timestamp.from(lapsedBefore())).param("limit", MAX_RESULTS)
                .query((rs, i) -> new Player(rs.getString("username"), avatar(rs, "avatar"),
                        rs.getBoolean("member"), rs.getBoolean("invited"), false))
                .list();
    }

    /**
     * Host only: the host's friends (A to Z), each with whether they're at the table already or
     * invited and waiting, so the invite dialog can offer one-tap invites.
     */
    public List<Player> friends(long tableId, UUID hostId) {
        hostTable(tableId, hostId);
        record Row(UUID id, Player player) {}
        List<Row> rows = jdbc.sql("""
                SELECT u.id, u.username, u.avatar,
                       EXISTS (SELECT 1 FROM private_table_members m
                               WHERE m.table_id = :t AND m.user_id = u.id) AS member,
                       EXISTS (SELECT 1 FROM private_table_invites i
                               WHERE i.table_id = :t AND i.user_id = u.id AND i.declined_at IS NULL
                                 AND i.sent_at > :since) AS invited
                FROM friendships f
                JOIN users u ON u.id = CASE WHEN f.requester_id = :host THEN f.addressee_id ELSE f.requester_id END
                WHERE (f.requester_id = :host OR f.addressee_id = :host) AND f.status = 'ACCEPTED'
                  AND u.deleted_at IS NULL
                ORDER BY lower(u.username)
                """)
                .param("t", tableId).param("host", hostId).param("since", Timestamp.from(lapsedBefore()))
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), new Player(rs.getString("username"),
                        avatar(rs, "avatar"), rs.getBoolean("member"), rs.getBoolean("invited"), false)))
                .list();
        Map<UUID, FriendStatus> status = presence.statusOf(rows.stream().map(Row::id).toList());
        return rows.stream().map(r -> {
            Player p = r.player();
            boolean online = status.getOrDefault(r.id(), FriendStatus.OFFLINE).online();
            return new Player(p.username(), p.avatar(), p.member(), p.invited(), online);
        }).toList();
    }

    /** Host only: everyone invited to the table, newest first. */
    public List<Sent> sent(long tableId, UUID hostId) {
        hostTable(tableId, hostId);
        return jdbc.sql("""
                SELECT i.id, u.username, u.avatar, i.sent_at, i.declined_at, i.sent_at > :since AS fresh,
                       EXISTS (SELECT 1 FROM private_table_members m
                               WHERE m.table_id = i.table_id AND m.user_id = i.user_id) AS member
                FROM private_table_invites i JOIN users u ON u.id = i.user_id
                WHERE i.table_id = :t AND u.deleted_at IS NULL
                ORDER BY i.sent_at DESC, i.id DESC
                """).param("t", tableId).param("since", Timestamp.from(lapsedBefore()))
                .query(PrivateTableInvites::sentRow).list();
    }

    /**
     * Host only: invites the player with this username (any case). Inviting someone already
     * invited and waiting changes nothing; after a decline or once it lapsed, it's sent afresh.
     *
     * @throws InvalidFieldException if there's no such player, or it's the host
     * @throws IllegalActionException if they're at the table already, the table is closing, or it
     *     has the most unanswered invites allowed
     */
    public Sent invite(long tableId, UUID hostId, String username) {
        PrivateTable table = hostTable(tableId, hostId);
        if (table.closing()) {
            throw new IllegalActionException("This table is closing");
        }
        String name = username == null ? "" : username.strip();
        UUID invitee = jdbc.sql("SELECT id FROM users WHERE lower(username) = lower(:n) AND deleted_at IS NULL")
                .param("n", name).query(UUID.class).optional()
                .orElseThrow(() -> new InvalidFieldException("username", "No player called " + name));
        if (invitee.equals(hostId)) {
            throw new InvalidFieldException("username", "That's you");
        }
        if (tables.isMember(tableId, invitee)) {
            throw new IllegalActionException(name + " is at this table already");
        }
        Instant now = clock.instant();
        long id = tx.execute(status -> {
            // Lock the table row so two quick invites can't both slip under the limit.
            jdbc.sql("SELECT id FROM poker_tables WHERE id = :t FOR UPDATE").param("t", tableId)
                    .query(Long.class).single();
            boolean waiting = jdbc.sql("""
                    SELECT 1 FROM private_table_invites
                    WHERE table_id = :t AND user_id = :u AND declined_at IS NULL AND sent_at > :since
                    """).param("t", tableId).param("u", invitee).param("since", Timestamp.from(lapsedBefore()))
                    .query(Integer.class).optional().isPresent();
            if (!waiting && waitingCount(tableId) >= props.maxWaitingInvites()) {
                throw new IllegalActionException("You have " + props.maxWaitingInvites()
                        + " invites waiting for an answer. Cancel one to invite someone else.");
            }
            return jdbc.sql("""
                    INSERT INTO private_table_invites (table_id, user_id, invited_by, sent_at)
                    VALUES (:t, :u, :by, :now)
                    ON CONFLICT (table_id, user_id) DO UPDATE
                        SET invited_by = EXCLUDED.invited_by,
                            sent_at = CASE WHEN private_table_invites.declined_at IS NULL
                                                AND private_table_invites.sent_at > :since
                                           THEN private_table_invites.sent_at ELSE EXCLUDED.sent_at END,
                            declined_at = NULL
                    RETURNING id
                    """).param("t", tableId).param("u", invitee).param("by", hostId)
                    .param("now", Timestamp.from(now)).param("since", Timestamp.from(lapsedBefore()))
                    .query(Long.class).single();
        });
        log.info("Private table invite sent: table={} invite={} user={}", tableId, id, invitee);
        return sent(tableId, hostId).stream().filter(s -> s.id() == id).findFirst().orElseThrow();
    }

    /**
     * Host only: takes back an invite (the player stops seeing it). A player who joined stays.
     *
     * @throws NoSuchElementException if the table has no such invite
     */
    public void cancel(long tableId, UUID hostId, long inviteId) {
        hostTable(tableId, hostId);
        int deleted = jdbc.sql("DELETE FROM private_table_invites WHERE id = :i AND table_id = :t")
                .param("i", inviteId).param("t", tableId).update();
        if (deleted == 0) {
            throw new NoSuchElementException("No invite " + inviteId);
        }
        log.info("Private table invite cancelled: table={} invite={}", tableId, inviteId);
    }

    /** Invites waiting for the user's answer, newest first: not lapsed, at open tables not closing. */
    public List<Received> received(UUID userId) {
        return jdbc.sql("""
                SELECT i.id AS invite_id, i.sent_at, i.table_id, b.username AS by_name, b.avatar AS by_avatar,
                       b.deleted_at IS NOT NULL AS by_deleted
                FROM private_table_invites i
                JOIN poker_tables t ON t.id = i.table_id
                JOIN users b ON b.id = i.invited_by
                WHERE i.user_id = :u AND i.declined_at IS NULL AND i.sent_at > :since
                  AND t.status = 'OPEN' AND t.close_requested_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM private_table_members m
                                  WHERE m.table_id = i.table_id AND m.user_id = i.user_id)
                ORDER BY i.sent_at DESC, i.id DESC
                """).param("u", userId).param("since", Timestamp.from(lapsedBefore()))
                .query((rs, i) -> new ReceivedRow(rs.getLong("invite_id"), rs.getString("by_name"),
                        avatar(rs, "by_avatar"), rs.getBoolean("by_deleted"),
                        rs.getTimestamp("sent_at").toInstant(), rs.getLong("table_id")))
                .list().stream()
                .flatMap(r -> tables.find(r.tableId()).stream()
                        .map(t -> new Received(r.id(), r.invitedBy(), r.avatar(), r.inviterDeleted(), r.sentAt(), t)))
                .toList();
    }

    /**
     * Joins the table the invite is for: the user becomes a member, so they can sit down there.
     *
     * @throws NoSuchElementException if the user has no such invite waiting (declined, cancelled,
     *     lapsed, or its table closed)
     * @throws IllegalActionException if the host is closing the table
     */
    public PrivateTable accept(long inviteId, UUID userId) {
        long tableId = waitingInvite(inviteId, userId);
        PrivateTable table = tables.find(tableId)
                .orElseThrow(() -> new NoSuchElementException("This invite doesn't work anymore"));
        if (table.closing()) {
            throw new IllegalActionException("This table is closing");
        }
        tables.addMember(tableId, userId);
        log.info("Private table invite accepted: table={} invite={} user={}", tableId, inviteId, userId);
        return tables.get(tableId, userId);
    }

    /**
     * Declines the invite: it stops showing, and the host sees Declined.
     *
     * @throws NoSuchElementException if the user has no such invite waiting
     */
    public void decline(long inviteId, UUID userId) {
        long tableId = waitingInvite(inviteId, userId);
        jdbc.sql("UPDATE private_table_invites SET declined_at = :now WHERE id = :i")
                .param("now", Timestamp.from(clock.instant())).param("i", inviteId).update();
        log.info("Private table invite declined: table={} invite={} user={}", tableId, inviteId, userId);
    }

    private record ReceivedRow(long id, String invitedBy, Avatar avatar, boolean inviterDeleted, Instant sentAt,
                               long tableId) {}

    private long waitingInvite(long inviteId, UUID userId) {
        return jdbc.sql("""
                SELECT table_id FROM private_table_invites
                WHERE id = :i AND user_id = :u AND declined_at IS NULL AND sent_at > :since
                """).param("i", inviteId).param("u", userId).param("since", Timestamp.from(lapsedBefore()))
                .query(Long.class).optional()
                .orElseThrow(() -> new NoSuchElementException("This invite doesn't work anymore"));
    }

    private int waitingCount(long tableId) {
        return jdbc.sql("""
                SELECT count(*) FROM private_table_invites i
                WHERE i.table_id = :t AND i.declined_at IS NULL AND i.sent_at > :since
                  AND NOT EXISTS (SELECT 1 FROM private_table_members m
                                  WHERE m.table_id = i.table_id AND m.user_id = i.user_id)
                """).param("t", tableId).param("since", Timestamp.from(lapsedBefore()))
                .query(Integer.class).single();
    }

    /** The open private table, if the user hosts it (else not found, or only-the-host). */
    private PrivateTable hostTable(long tableId, UUID userId) {
        PrivateTable table = tables.get(tableId, userId);
        PrivateTables.requireHost(table, userId);
        return table;
    }

    private Instant lapsedBefore() {
        return clock.instant().minus(props.inviteExpiry());
    }

    /** The status is worked out in SQL, like every other lapse check (same rounding of times). */
    private static Sent sentRow(ResultSet rs, int i) throws SQLException {
        Instant sentAt = rs.getTimestamp("sent_at").toInstant();
        Status status;
        if (rs.getBoolean("member")) {
            status = Status.JOINED;
        } else if (rs.getTimestamp("declined_at") != null) {
            status = Status.DECLINED;
        } else if (!rs.getBoolean("fresh")) {
            status = Status.EXPIRED;
        } else {
            status = Status.WAITING;
        }
        return new Sent(rs.getLong("id"), rs.getString("username"), avatar(rs, "avatar"), status, sentAt);
    }

    private static Avatar avatar(ResultSet rs, String column) throws SQLException {
        String value = rs.getString(column);
        return value == null ? null : Avatar.valueOf(value);
    }
}
