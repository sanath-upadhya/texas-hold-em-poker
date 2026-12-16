package io.github.sanathupadhya.friends;

import io.github.sanathupadhya.users.AccountDeletedEvent;
import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import io.github.sanathupadhya.webbasics.NotAllowedException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/**
 * Friends. A player finds someone by username ({@link #search}) and sends a request
 * ({@link #request}); the other player accepts or declines it, or the sender cancels it. Asking
 * someone who already asked you makes you friends at once. Declining, cancelling and removing a
 * friend delete the row and tell nobody, so either player can ask again later. Deleted accounts
 * never show (their rows are deleted with the account, {@link #forgetUser}).
 *
 * <p>Only the {@code friendships} table is this module's; accounts come from the app's
 * {@link UserDirectory} and online status from its {@link FriendPresence}.
 */
public class Friends {

    private static final Logger log = LoggerFactory.getLogger(Friends.class);

    /** Fewest letters to search with, and most players a search returns. */
    public static final int MIN_SEARCH = 2;
    static final int MAX_RESULTS = 8;

    /** How a player a search found stands with you. */
    public enum Relation { NONE, FRIEND, REQUEST_SENT, REQUEST_RECEIVED }

    /** A friend, with whether they're online and what they're doing ({@link FriendPresence}). */
    public record Friend(UUID id, String username, String avatar, Instant since, FriendStatus status) {}

    public record Request(long id, String username, String avatar, Instant sentAt) {}

    public record Found(String username, String avatar, Relation relation) {}

    /** Everything on the friends card: friends A to Z, requests newest first. */
    public record Overview(List<Friend> friends, List<Request> received, List<Request> sent) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final FriendProperties props;
    private final UserDirectory users;
    private final FriendPresence presence;

    public Friends(JdbcClient jdbc, Clock clock, FriendProperties props, UserDirectory users,
                   FriendPresence presence) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
        this.users = users;
        this.presence = presence;
    }

    public FriendProperties properties() {
        return props;
    }

    public Overview overview(UUID me) {
        record Row(UUID other, Instant since) {}
        List<Row> rows = jdbc.sql("""
                SELECT CASE WHEN requester_id = :me THEN addressee_id ELSE requester_id END AS other, accepted_at
                FROM friendships
                WHERE (requester_id = :me OR addressee_id = :me) AND status = 'ACCEPTED'
                """).param("me", me)
                .query((rs, i) -> new Row(rs.getObject("other", UUID.class),
                        rs.getTimestamp("accepted_at").toInstant()))
                .list();
        Map<UUID, DirectoryUser> accounts = live(rows.stream().map(Row::other));
        Map<UUID, FriendStatus> status = accounts.isEmpty() ? Map.of() : presence.statusOf(accounts.keySet());
        List<Friend> friends = rows.stream()
                .filter(r -> accounts.containsKey(r.other()))
                .map(r -> {
                    DirectoryUser u = accounts.get(r.other());
                    return new Friend(u.id(), u.username(), u.avatar(), r.since(),
                            status.getOrDefault(u.id(), FriendStatus.OFFLINE));
                })
                .sorted(Comparator.comparing((Friend f) -> f.username().toLowerCase(Locale.ROOT)))
                .toList();
        List<Request> received = requests("addressee_id", "requester_id", me);
        List<Request> sent = requests("requester_id", "addressee_id", me);
        return new Overview(friends, received, sent);
    }

    private List<Request> requests(String mine, String otherColumn, UUID me) {
        record Row(long id, UUID other, Instant sentAt) {}
        List<Row> rows = jdbc.sql("""
                SELECT id, %s AS other, created_at FROM friendships
                WHERE %s = :me AND status = 'PENDING'
                ORDER BY created_at DESC, id DESC
                """.formatted(otherColumn, mine)).param("me", me)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getObject("other", UUID.class),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
        Map<UUID, DirectoryUser> accounts = live(rows.stream().map(Row::other));
        return rows.stream()
                .filter(r -> accounts.containsKey(r.other()))
                .map(r -> {
                    DirectoryUser u = accounts.get(r.other());
                    return new Request(r.id(), u.username(), u.avatar(), r.sentAt());
                })
                .toList();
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
        List<DirectoryUser> found = users.search(q, MAX_RESULTS, Set.of(me));
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, Pair> pairs = new HashMap<>();
        jdbc.sql("""
                SELECT CASE WHEN requester_id = :me THEN addressee_id ELSE requester_id END AS other,
                       status, requester_id = :me AS mine
                FROM friendships
                WHERE (requester_id = :me AND addressee_id IN (:ids)) OR (addressee_id = :me AND requester_id IN (:ids))
                """).param("me", me).param("ids", found.stream().map(DirectoryUser::id).toList())
                .query((rs, i) -> new Pair(rs.getObject("other", UUID.class), rs.getString("status"),
                        rs.getBoolean("mine")))
                .list().forEach(p -> pairs.put(p.other(), p));
        return found.stream()
                .map(u -> new Found(u.username(), u.avatar(), relation(pairs.get(u.id()))))
                .toList();
    }

    private static Relation relation(Pair pair) {
        if (pair == null) return Relation.NONE;
        if (pair.status().equals("ACCEPTED")) return Relation.FRIEND;
        return pair.mine() ? Relation.REQUEST_SENT : Relation.REQUEST_RECEIVED;
    }

    /**
     * Sends a friend request to the player with this username (any case). Asking again while it
     * waits changes nothing; if they already asked you, you become friends.
     *
     * @return true if you are now friends, false if the request is waiting for their answer
     * @throws InvalidFieldException if there's no such player, or it's you
     * @throws NotAllowedException if you're friends already, or a limit is reached
     */
    @Transactional
    public boolean request(UUID me, String username) {
        String name = username == null ? "" : username.strip();
        UUID other = users.findByUsername(name).map(DirectoryUser::id)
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
                throw new NotAllowedException("You're friends with " + name + " already");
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
            throw new NotAllowedException("You have " + props.maxWaitingRequests()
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
     * @throws NotAllowedException if either of you has the most friends allowed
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
        Optional<UUID> other = users.findByUsername(username == null ? "" : username).map(DirectoryUser::id);
        int deleted = other.map(o -> jdbc.sql("""
                DELETE FROM friendships
                WHERE status = 'ACCEPTED'
                  AND ((requester_id = :me AND addressee_id = :o) OR (addressee_id = :me AND requester_id = :o))
                """).param("me", me).param("o", o).update()).orElse(0);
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

    /** A friendship row as seen from one player: the other player, its status, whether you asked. */
    private record Pair(UUID other, String status, boolean mine) {}

    /** The live accounts among these ids. */
    private Map<UUID, DirectoryUser> live(Stream<UUID> ids) {
        List<UUID> list = ids.distinct().toList();
        if (list.isEmpty()) {
            return Map.of();
        }
        Map<UUID, DirectoryUser> result = new HashMap<>(users.findAllById(list));
        result.values().removeIf(DirectoryUser::deleted);
        return result;
    }

    /** The other player of a waiting request where you are {@code myColumn}. */
    private UUID pendingFor(long requestId, String myColumn, UUID me) {
        String other = myColumn.equals("addressee_id") ? "requester_id" : "addressee_id";
        return jdbc.sql("""
                SELECT %s FROM friendships WHERE id = :id AND %s = :me AND status = 'PENDING'
                """.formatted(other, myColumn))
                .param("id", requestId).param("me", me).query(UUID.class).optional()
                .filter(id -> users.findById(id).isPresent())
                .orElseThrow(() -> new NoSuchElementException("No friend request " + requestId));
    }

    private void acceptRow(long requestId, UUID me, UUID other) {
        checkFriendLimit(me, "You have");
        String otherName = users.findAllById(List.of(other)).get(other).username();
        checkFriendLimit(other, otherName + " has");
        jdbc.sql("UPDATE friendships SET status = 'ACCEPTED', accepted_at = :now WHERE id = :id")
                .param("now", Timestamp.from(clock.instant())).param("id", requestId).update();
        log.info("Friend request accepted: request={} by={}", requestId, me);
    }

    private void checkFriendLimit(UUID user, String who) {
        if (friendCount(user) >= props.maxFriends()) {
            throw new NotAllowedException(who + " the most friends allowed (" + props.maxFriends() + ")");
        }
    }

    private int friendCount(UUID user) {
        return jdbc.sql("""
                SELECT count(*) FROM friendships
                WHERE (requester_id = :u OR addressee_id = :u) AND status = 'ACCEPTED'
                """).param("u", user).query(Integer.class).single();
    }

    /**
     * Both players' locks (Postgres advisory locks for this transaction), in a fixed order, so two
     * requests at once can't slip past a limit.
     */
    private void lockUsers(UUID a, UUID b) {
        for (UUID id : a.compareTo(b) <= 0 ? List.of(a, b) : List.of(b, a)) {
            jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))").param("key", "friends:" + id)
                    .query((rs, i) -> 0).single();
        }
    }
}
