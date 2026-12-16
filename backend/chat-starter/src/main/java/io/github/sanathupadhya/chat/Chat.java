package io.github.sanathupadhya.chat;

import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.NotAllowedException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Chat rooms. A player writes in a room ({@link #send}) if {@link ChatRoomAccess} allows it;
 * opening a room shows the latest few ({@link #recent}). Swear words are masked
 * ({@link ChatFilter}), and a player who writes too fast is asked to slow down (counted on each
 * server). Messages are deleted after {@code retention} ({@link #purge}, needs scheduling on).
 *
 * <p>Delivery is the app's: send the returned message to whoever watches the room. Who someone
 * muted ({@link ChatMutes}) is for the app to filter, so a room reads the same for everyone.
 */
public class Chat {

    private static final Logger log = LoggerFactory.getLogger(Chat.class);

    /** The longest room key. */
    public static final int MAX_ROOM_LENGTH = 64;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ChatProperties props;
    private final UserDirectory users;
    private final ChatRoomAccess access;
    /** When each player last sent, newest last, within the burst window (per server). */
    private final Map<UUID, Deque<Instant>> recentSends = new ConcurrentHashMap<>();

    public Chat(JdbcClient jdbc, Clock clock, ChatProperties props, UserDirectory users, ChatRoomAccess access) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
        this.users = users;
        this.access = access;
    }

    public ChatProperties properties() {
        return props;
    }

    /**
     * Stores a message and returns it as everyone sees it.
     *
     * @throws IllegalArgumentException if the text is empty or too long, or the room key isn't 1-64 characters
     * @throws NotAllowedException if the player writes too fast or the account is gone, or what
     *     {@link ChatRoomAccess} throws
     */
    public ChatMessage send(String room, UUID userId, String text) {
        checkRoom(room);
        String clean = clean(text);
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Write a message first");
        }
        if (clean.codePointCount(0, clean.length()) > props.maxLength()) {
            throw new IllegalArgumentException("Messages can be at most " + props.maxLength() + " characters");
        }
        access.checkCanWrite(room, userId);
        DirectoryUser sender = users.findAllById(List.of(userId)).get(userId);
        if (sender == null || sender.deleted()) {
            throw new NotAllowedException("This account can't chat");
        }
        // Postgres keeps microseconds: return the time as it's stored.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        takeTurn(userId, now);
        String shown = ChatFilter.mask(clean);
        long id = jdbc.sql("""
                INSERT INTO chat_messages (room, user_id, text, created_at)
                VALUES (:room, :u, :text, :now) RETURNING id
                """).param("room", room).param("u", userId).param("text", shown)
                .param("now", Timestamp.from(now)).query(Long.class).single();
        log.info("Chat message sent: room={} user={} id={} length={} masked={}", room, sender.username(), id,
                shown.length(), !shown.equals(clean));
        return new ChatMessage(id, room, userId, sender.username(), sender.avatar(), shown, now);
    }

    /** The latest messages in a room (up to {@code historySize}, within {@code historyWindow}), oldest first. */
    public List<ChatMessage> recent(String room) {
        checkRoom(room);
        if (props.historySize() == 0) {
            return List.of();
        }
        Instant since = clock.instant().minus(props.historyWindow());
        record Row(long id, UUID userId, String text, Instant sentAt) {}
        List<Row> newestFirst = jdbc.sql("""
                SELECT id, user_id, text, created_at FROM chat_messages
                WHERE room = :room AND created_at >= :since
                ORDER BY created_at DESC, id DESC
                LIMIT :n
                """).param("room", room).param("since", Timestamp.from(since)).param("n", props.historySize())
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getObject("user_id", UUID.class),
                        rs.getString("text"), rs.getTimestamp("created_at").toInstant()))
                .list();
        Map<UUID, DirectoryUser> found = users.findAllById(newestFirst.stream().map(Row::userId).distinct().toList());
        return newestFirst.reversed().stream().map(r -> {
            DirectoryUser u = found.get(r.userId());
            boolean gone = u == null || u.deleted();
            return new ChatMessage(r.id(), room, r.userId(), gone ? DirectoryUser.DELETED_NAME : u.username(),
                    gone ? null : u.avatar(), r.text(), r.sentAt());
        }).toList();
    }

    /** Deletes messages older than {@code retention}. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT2M")
    public void purge() {
        Instant before = clock.instant().minus(props.retention());
        int deleted = jdbc.sql("DELETE FROM chat_messages WHERE created_at < :before")
                .param("before", Timestamp.from(before)).update();
        if (deleted > 0) {
            log.info("Old chat messages deleted: rows={} before={}", deleted, before);
        }
        Instant windowStart = clock.instant().minus(props.burstWindow());
        recentSends.values().removeIf(sends -> {
            synchronized (sends) {
                return sends.isEmpty() || sends.peekLast().isBefore(windowStart);
            }
        });
    }

    /** Counts this send, or refuses it if the player already sent the most allowed in the window. */
    private void takeTurn(UUID userId, Instant now) {
        Deque<Instant> sends = recentSends.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (sends) {
            Instant windowStart = now.minus(props.burstWindow());
            while (!sends.isEmpty() && !sends.peekFirst().isAfter(windowStart)) {
                sends.pollFirst();
            }
            if (sends.size() >= props.burstMessages()) {
                throw new NotAllowedException("Slow down: you can send " + props.burstMessages()
                        + " messages every " + props.burstWindow().toSeconds() + " seconds");
            }
            sends.addLast(now);
        }
    }

    private static void checkRoom(String room) {
        if (room == null || room.isEmpty() || room.length() > MAX_ROOM_LENGTH) {
            throw new IllegalArgumentException("A room key is 1 to " + MAX_ROOM_LENGTH + " characters");
        }
    }

    /** Trims, turns line breaks and tabs into spaces, drops other control characters. */
    static String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("[[\\p{Cc}\\p{Cf}]&&[^\\u200D]]", "")
                .strip();
    }
}
