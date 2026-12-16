package com.poker.holdem.friends;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import io.github.sanathupadhya.users.AccountDeletedEvent;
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
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Friends. A player finds someone by username ({@link #search}) and sends a request
 * ({@link #request}); the other player accepts or declines it, or the sender cancels it. Asking
 * someone who already asked you makes you friends at once. Declining, cancelling and removing a
 * friend delete the row and tell nobody, so either player can ask again later. Deleted accounts
 * never show (their rows are deleted with the account, {@link #forgetUser}).
 */
@Service
@EnableConfigurationProperties(FriendProperties.class)
public class Friends {

    private static final Logger log = LoggerFactory.getLogger(Friends.class);

    /** Fewest letters to search with, and most players a search returns. */
    public static final int MIN_SEARCH = 2;
    static final int MAX_RESULTS = 8;

    /** How a player a search found stands with you. */
    public enum Relation { NONE, FRIEND, REQUEST_SENT, REQUEST_RECEIVED }

    /** A friend, with whether they're online or playing ({@link Presence}). */
    public record Friend(String username, Avatar avatar, Instant since, Presence.Status presence) {}

    public record Request(long id, String username, Avatar avatar, Instant sentAt) {}

    public record Found(String username, Avatar avatar, Relation relation) {}

    /** Everything on the friends card: friends A to Z, requests newest first. */
    public record Overview(List<Friend> friends, List<Request> received, List<Request> sent) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final FriendProperties props;
    private final Presence presence;

    public Friends(JdbcClient jdbc, Clock clock, FriendProperties props, Presence presence) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
        this.presence = presence;
    }

    public FriendProperties properties() {
        return props;
    }

    public Overview overview(UUID me) {
        record Row(UUID id, String username, Avatar avatar, Instant since) {}
        List<Row> rows = jdbc.sql("""
                SELECT u.id, u.username, u.avatar, f.accepted_at
                FROM friendships f
                JOIN users u ON u.id = CASE WHEN f.requester_id = :me THEN f.addressee_id ELSE f.requester_id END
                WHERE (f.requester_id = :me OR f.addressee_id = :me) AND f.status = 'ACCEPTED'
                  AND u.deleted_at IS NULL
                ORDER BY lower(u.username)
                """).param("me", me)
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("username"), avatar(rs),
                        rs.getTimestamp("accepted_at").toInstant()))
                .list();
        Map<UUID, Presence.Status> status = presence.of(rows.stream().map(Row::id).toList());
        List<Friend> friends = rows.stream()
                .map(r -> new Friend(r.username(), r.avatar(), r.since(),
                        status.getOrDefault(r.id(), Presence.Status.OFFLINE)))
                .toList();
        List<Request> received = requests("f.addressee_id = :me", "f.requester_id", me);
        List<Request> sent = requests("f.requester_id = :me", "f.addressee_id", me);
        return new Overview(friends, received, sent);
    }

    private List<Request> requests(String mine, String otherColumn, UUID me) {
        return jdbc.sql("""
                SELECT f.id, u.username, u.avatar, f.created_at
                FROM friendships f JOIN users u ON u.id = %s
                WHERE %s AND f.status = 'PENDING' AND u.deleted_at IS NULL
                ORDER BY f.created_at DESC, f.id DESC
                """.formatted(otherColumn, mine)).param("me", me)
                .query((rs, i) -> new Request(rs.getLong("id"), rs.getString("username"), avatar(rs),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /**
     * Players whose username starts with {@code query} (any case), exact match first, leaving out
     * you and deleted accounts, each with how they stand with you.
     *
     * @throws InvalidFieldException if the query is shorter than {@link #MIN_SEARCH}
     */
    public List<Found> search(UUID me, String query) {
        String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (q.length() < MIN_SEARCH) {
            throw new InvalidFieldException("q", "Type at least " + MIN_SEARCH + " letters");
        }
        String like = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return jdbc.sql("""
                SELECT u.username, u.avatar, f.status, f.requester_id = :me AS mine
                FROM users u
                LEFT JOIN friendships f
                       ON LEAST(f.requester_id, f.addressee_id) = LEAST(u.id, CAST(:me AS uuid))
                      AND GREATEST(f.requester_id, f.addressee_id) = GREATEST(u.id, CAST(:me AS uuid))
                WHERE lower(u.username) LIKE :like AND u.deleted_at IS NULL AND u.id <> :me
                ORDER BY (lower(u.username) = :q) DESC, length(u.username), lower(u.username)
                LIMIT :limit
                """).param("me", me).param("like", like).param("q", q).param("limit", MAX_RESULTS)
                .query((rs, i) -> new Found(rs.getString("username"), avatar(rs), relation(rs)))
                .list();
    }

    private static Relation relation(ResultSet rs) throws SQLException {
        String status = rs.getString("status");
        if (status == null) return Relation.NONE;
        if (status.equals("ACCEPTED")) return Relation.FRIEND;
        return rs.getBoolean("mine") ? Relation.REQUEST_SENT : Relation.REQUEST_RECEIVED;
    }

    /**
     * Sends a friend request to the player with this username (any case). Asking again while it
     * waits changes nothing; if they already asked you, you become friends.
     *
     * @return true if you are now friends, false if the request is waiting for their answer
     * @throws InvalidFieldException if there's no such player, or it's you
     * @throws IllegalActionException if you're friends already, or a limit is reached
     */
    @Transactional
    public boolean request(UUID me, String username) {
        String name = username == null ? "" : username.strip();
        UUID other = jdbc.sql("SELECT id FROM users WHERE lower(username) = lower(:n) AND deleted_at IS NULL")
                .param("n", name).query(UUID.class).optional()
                .orElseThrow(() -> new InvalidFieldException("username", "No player called " + name));
        if (other.equals(me)) {
            throw new InvalidFieldException("username", "That's you");
        }
        lockUsers(me, other);
        var existing = jdbc.sql("""
                SELECT id, status, requester_id FROM friendships
                WHERE LEAST(requester_id, addressee_id) = LEAST(CAST(:a AS uuid), CAST(:b AS uuid))
                  AND GREATEST(requester_id, addressee_id) = GREATEST(CAST(:a AS uuid), CAST(:b AS uuid))
                """).param("a", me).param("b", other)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getString("status"),
                        rs.getObject("requester_id", UUID.class)))
                .optional();
        if (existing.isPresent()) {
            Row row = existing.get();
            if (row.status().equals("ACCEPTED")) {
                throw new IllegalActionException("You're friends with " + name + " already");
            }
            if (row.requester().equals(me)) {
                return false;
            }
            acceptRow(row.id(), me, other);
            return true;
        }
        checkFriendLimit(me, "You have");
        int waiting = jdbc.sql("SELECT count(*) FROM friendships WHERE requester_id = :me AND status = 'PENDING'")
                .param("me", me).query(Integer.class).single();
        if (waiting >= props.maxWaitingRequests()) {
            throw new IllegalActionException("You have " + props.maxWaitingRequests()
                    + " friend requests waiting for an answer. Cancel one to ask someone else.");
        }
        long id = jdbc.sql("""
                INSERT INTO friendships (requester_id, addressee_id, status, created_at)
                VALUES (:me, :other, 'PENDING', :now) RETURNING id
                """).param("me", me).param("other", other).param("now", Timestamp.from(clock.instant()))
                .query(Long.class).single();
        log.info("Friend request sent: request={} from={} to={}", id, me, other);
        return false;
    }

    /**
     * Accepts a friend request sent to you.
     *
     * @throws NoSuchElementException if there's no such request for you (cancelled, or answered)
     * @throws IllegalActionException if either of you has the most friends allowed
     */
    @Transactional
    public void accept(UUID me, long requestId) {
        UUID from = pendingFor(requestId, "addressee_id", me);
        lockUsers(me, from);
        acceptRow(requestId, me, from);
    }

    /** Declines a friend request sent to you; the sender isn't told. */
    @Transactional
    public void decline(UUID me, long requestId) {
        pendingFor(requestId, "addressee_id", me);
        jdbc.sql("DELETE FROM friendships WHERE id = :id").param("id", requestId).update();
        log.info("Friend request declined: request={} by={}", requestId, me);
    }

    /** Takes back a friend request you sent. */
    @Transactional
    public void cancel(UUID me, long requestId) {
        pendingFor(requestId, "requester_id", me);
        jdbc.sql("DELETE FROM friendships WHERE id = :id").param("id", requestId).update();
        log.info("Friend request cancelled: request={} by={}", requestId, me);
    }

    /**
     * Removes a friend; they aren't told.
     *
     * @throws NoSuchElementException if you aren't friends with a player of that name
     */
    @Transactional
    public void remove(UUID me, String username) {
        int deleted = jdbc.sql("""
                DELETE FROM friendships f USING users u
                WHERE lower(u.username) = lower(:n) AND u.deleted_at IS NULL AND f.status = 'ACCEPTED'
                  AND ((f.requester_id = :me AND f.addressee_id = u.id)
                       OR (f.addressee_id = :me AND f.requester_id = u.id))
                """).param("n", username == null ? "" : username.strip()).param("me", me).update();
        if (deleted == 0) {
            throw new NoSuchElementException("You aren't friends with " + username);
        }
        log.info("Friend removed: by={}", me);
    }

    /**
     * Makes a new player and the one who invited them friends at once, with no request to answer.
     * If either already has the most friends allowed, the new player's friend request waits for the
     * inviter instead.
     *
     * @return true if they are now friends, false if a request is waiting
     */
    @Transactional
    public boolean befriendInvited(UUID inviter, UUID newPlayer) {
        lockUsers(inviter, newPlayer);
        boolean full = friendCount(inviter) >= props.maxFriends() || friendCount(newPlayer) >= props.maxFriends();
        Timestamp now = Timestamp.from(clock.instant());
        // A brand-new account has no friendships yet, so this can't clash with an existing row.
        jdbc.sql("""
                INSERT INTO friendships (requester_id, addressee_id, status, created_at, accepted_at)
                VALUES (:from, :to, :status, :now, CASE WHEN :full THEN NULL ELSE CAST(:now AS timestamptz) END)
                """).param("from", newPlayer).param("to", inviter).param("status", full ? "PENDING" : "ACCEPTED")
                .param("now", now).param("full", full).update();
        log.info("Invited player {}: inviter={} newPlayer={}", full ? "asked to be friends" : "befriended",
                inviter, newPlayer);
        return !full;
    }

    /** Removes the account's rows when it's deleted, in the deleting transaction. */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        forgetUser(event.userId());
    }

    /** A deleted account leaves no friends or requests behind. */
    public void forgetUser(UUID userId) {
        int deleted = jdbc.sql("DELETE FROM friendships WHERE requester_id = :u OR addressee_id = :u")
                .param("u", userId).update();
        if (deleted > 0) {
            log.info("Friendships removed with account: user={} rows={}", userId, deleted);
        }
    }

    private record Row(long id, String status, UUID requester) {}

    /** The other player of a waiting request where you are {@code myColumn}. */
    private UUID pendingFor(long requestId, String myColumn, UUID me) {
        String other = myColumn.equals("addressee_id") ? "requester_id" : "addressee_id";
        return jdbc.sql("""
                SELECT f.%s FROM friendships f JOIN users u ON u.id = f.%s
                WHERE f.id = :id AND f.%s = :me AND f.status = 'PENDING' AND u.deleted_at IS NULL
                """.formatted(other, other, myColumn))
                .param("id", requestId).param("me", me).query(UUID.class).optional()
                .orElseThrow(() -> new NoSuchElementException("No friend request " + requestId));
    }

    private void acceptRow(long requestId, UUID me, UUID other) {
        checkFriendLimit(me, "You have");
        String otherName = jdbc.sql("SELECT username FROM users WHERE id = :u").param("u", other)
                .query(String.class).single();
        checkFriendLimit(other, otherName + " has");
        jdbc.sql("UPDATE friendships SET status = 'ACCEPTED', accepted_at = :now WHERE id = :id")
                .param("now", Timestamp.from(clock.instant())).param("id", requestId).update();
        log.info("Friend request accepted: request={} by={}", requestId, me);
    }

    private void checkFriendLimit(UUID user, String who) {
        if (friendCount(user) >= props.maxFriends()) {
            throw new IllegalActionException(who + " the most friends allowed (" + props.maxFriends() + ")");
        }
    }

    private int friendCount(UUID user) {
        return jdbc.sql("""
                SELECT count(*) FROM friendships
                WHERE (requester_id = :u OR addressee_id = :u) AND status = 'ACCEPTED'
                """).param("u", user).query(Integer.class).single();
    }

    /** Both players' rows, in a fixed order, so two requests at once can't slip past a limit. */
    private void lockUsers(UUID a, UUID b) {
        jdbc.sql("SELECT id FROM users WHERE id IN (:a, :b) ORDER BY id FOR UPDATE")
                .param("a", a).param("b", b).query(UUID.class).list();
    }

    private static Avatar avatar(ResultSet rs) throws SQLException {
        String value = rs.getString("avatar");
        return value == null ? null : Avatar.valueOf(value);
    }
}
