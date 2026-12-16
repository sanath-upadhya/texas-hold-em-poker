package com.poker.holdem.friends;

import io.github.sanathupadhya.friends.FriendActivity;
import io.github.sanathupadhya.friends.FriendPresence;
import io.github.sanathupadhya.friends.FriendProperties;
import io.github.sanathupadhya.friends.FriendStatus;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Whether players are online, for their friends (the friends-starter's {@link FriendPresence}). Every signed-in request and every message on the
 * table socket (its ping comes every 25 s) {@link #touch touches} the player, which writes
 * {@code users.last_seen_at} at most once per {@code app.presence.last-seen-interval}; a player seen
 * within {@code online-window} is online. A player seen that recently with a seat at an open table
 * or a running practice table is playing, which counts as online too. A seat alone is not
 * enough: a player who closed the tab stays seated (and sitting in) until they leave. Private tables are never named. A player who chose
 * "Appear offline" is offline, last seen no later than when they turned it on.
 */
@Service
@EnableConfigurationProperties(PresenceProperties.class)
public class Presence implements FriendPresence {

    private static final Logger log = LoggerFactory.getLogger(Presence.class);
    /** Past this many remembered writes, the stale ones are dropped. */
    private static final int MAX_REMEMBERED = 10_000;

    /**
     * Where a player is playing, the {@link FriendActivity#kind()} the frontend reads; the table id
     * and name only for public tables.
     */
    public enum Kind { PUBLIC, PRIVATE, PRACTICE }

    private final JdbcClient jdbc;
    private final Clock clock;
    private final PresenceProperties props;
    /** When this server last wrote each player's {@code last_seen_at}. */
    private final Map<UUID, Instant> written = new ConcurrentHashMap<>();

    public Presence(JdbcClient jdbc, Clock clock, PresenceProperties props, FriendProperties friends) {
        props.check(friends);
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
    }

    /** The player is using the app now. Cheap: writes at most once per last-seen-interval. */
    public void touch(UUID userId) {
        Instant now = clock.instant();
        Instant last = written.get(userId);
        if (last != null && last.plus(props.lastSeenInterval()).isAfter(now)) {
            return;
        }
        written.put(userId, now);
        if (written.size() > MAX_REMEMBERED) {
            Instant stale = now.minus(props.lastSeenInterval());
            written.values().removeIf(at -> at.isBefore(stale));
        }
        try {
            jdbc.sql("UPDATE users SET last_seen_at = :now WHERE id = :id")
                    .param("now", Timestamp.from(now.truncatedTo(ChronoUnit.SECONDS))).param("id", userId).update();
        } catch (RuntimeException e) {
            written.remove(userId);
            log.warn("Last seen not saved: user={} error={}", userId, e.toString());
        }
    }

    /** Each of these players' status; players not found are offline. */
    @Override
    public Map<UUID, FriendStatus> statusOf(Collection<UUID> userIds) {
        Map<UUID, FriendStatus> result = new HashMap<>();
        if (userIds.isEmpty()) {
            return result;
        }
        Instant since = clock.instant().minus(props.onlineWindow());
        jdbc.sql("""
                SELECT u.id, u.last_seen_at, u.appear_offline_since, seat.id AS table_id, seat.name AS table_name, seat.private,
                       EXISTS (SELECT 1 FROM practice_tables p JOIN server_nodes n ON n.node_id = p.owner_node
                               WHERE p.user_id = u.id AND u.last_seen_at > :since
                                 AND n.last_seen > now() - :windowMs * interval '1 millisecond') AS practicing
                FROM users u
                LEFT JOIN LATERAL (
                    SELECT t.id, t.name, t.host_user_id IS NOT NULL AS private
                    FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
                    WHERE s.user_id = u.id AND t.status = 'OPEN'
                      AND u.last_seen_at > :since
                    ORDER BY s.joined_at DESC LIMIT 1) seat ON true
                WHERE u.id IN (:ids)
                """)
                .param("ids", userIds).param("since", Timestamp.from(since))
                .param("windowMs", props.onlineWindow().toMillis())
                .query((rs, i) -> {
                    Timestamp seen = rs.getTimestamp("last_seen_at");
                    Instant lastSeen = seen == null ? null : seen.toInstant();
                    Timestamp hidden = rs.getTimestamp("appear_offline_since");
                    if (hidden != null) {
                        // Last seen stops when they turned it on, like any friend who went offline.
                        Instant from = hidden.toInstant().truncatedTo(ChronoUnit.SECONDS);
                        Instant shown = lastSeen == null || !lastSeen.isAfter(from) ? lastSeen : from;
                        return Map.entry(rs.getObject("id", UUID.class), new FriendStatus(false, shown, null));
                    }
                    FriendActivity playing = null;
                    long tableId = rs.getLong("table_id");
                    if (!rs.wasNull()) {
                        playing = rs.getBoolean("private")
                                ? new FriendActivity(Kind.PRIVATE.name(), null, null)
                                : new FriendActivity(Kind.PUBLIC.name(), tableId, rs.getString("table_name"));
                    } else if (rs.getBoolean("practicing")) {
                        playing = new FriendActivity(Kind.PRACTICE.name(), null, null);
                    }
                    boolean online = playing != null || (lastSeen != null && lastSeen.isAfter(since));
                    return Map.entry(rs.getObject("id", UUID.class), new FriendStatus(online, lastSeen, playing));
                })
                .list().forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }
}
