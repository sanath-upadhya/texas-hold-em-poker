package com.poker.holdem.chat;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Table chat. Players seated at a public or private table write ({@link #send}); everyone who
 * watches the table reads, and on opening it gets the latest few ({@link #recent}). Practice
 * tables have no chat. Swear words are masked ({@link ChatFilter}), and a player who writes too
 * fast is asked to slow down. Messages are deleted after {@code retention} ({@link #purge}).
 *
 * <p>Delivery is the caller's: the table socket publishes the result to the table's watchers.
 * Who someone muted ({@link ChatMutes}) is filtered by the app, so chat is the same for everyone.
 */
@Service
@EnableConfigurationProperties(ChatProperties.class)
public class TableChat {

    private static final Logger log = LoggerFactory.getLogger(TableChat.class);
    public static final String DELETED_PLAYER = "Deleted player";

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ChatProperties props;
    /** When each player last sent, newest last, within the burst window (per server). */
    private final Map<UUID, Deque<Instant>> recentSends = new ConcurrentHashMap<>();

    public TableChat(JdbcClient jdbc, Clock clock, ChatProperties props) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
    }

    public ChatProperties properties() {
        return props;
    }

    /** Whether a table has chat at all (practice tables, with negative ids, don't). */
    public static boolean hasChat(long tableId) {
        return tableId > 0;
    }

    /**
     * Stores a message from a player seated at the table and returns it as everyone sees it.
     *
     * @throws IllegalArgumentException if the text is empty, too long, or the table has no chat
     * @throws IllegalActionException if the player isn't seated there, or writes too fast
     */
    public ChatMessage send(long tableId, UUID userId, String text) {
        if (!hasChat(tableId)) {
            throw new IllegalArgumentException("Practice tables have no chat");
        }
        String clean = clean(text);
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Write a message first");
        }
        if (clean.codePointCount(0, clean.length()) > props.maxLength()) {
            throw new IllegalArgumentException("Messages can be at most " + props.maxLength() + " characters");
        }
        record Sender(String username, Avatar avatar) {}
        Sender sender = jdbc.sql("""
                SELECT u.username, u.avatar FROM table_seats s
                JOIN poker_tables t ON t.id = s.table_id
                JOIN users u ON u.id = s.user_id
                WHERE s.table_id = :t AND s.user_id = :u AND t.status = 'OPEN' AND u.deleted_at IS NULL
                """).param("t", tableId).param("u", userId)
                .query((rs, i) -> new Sender(rs.getString("username"), avatar(rs)))
                .optional()
                .orElseThrow(() -> new IllegalActionException("Take a seat to chat"));
        Instant now = clock.instant();
        takeTurn(userId, now);
        String shown = ChatFilter.mask(clean);
        long id = jdbc.sql("""
                INSERT INTO table_chat_messages (table_id, user_id, text, created_at)
                VALUES (:t, :u, :text, :now) RETURNING id
                """).param("t", tableId).param("u", userId).param("text", shown)
                .param("now", Timestamp.from(now)).query(Long.class).single();
        log.info("Chat message sent: table={} user={} id={} length={} masked={}", tableId, sender.username(), id,
                shown.length(), !shown.equals(clean));
        return new ChatMessage(id, tableId, sender.username(), sender.avatar(), shown, now);
    }

    /** The latest messages at a table (up to {@code historySize}, within {@code historyWindow}), oldest first. */
    public List<ChatMessage> recent(long tableId) {
        if (!hasChat(tableId) || props.historySize() == 0) {
            return List.of();
        }
        Instant since = clock.instant().minus(props.historyWindow());
        List<ChatMessage> newestFirst = jdbc.sql("""
                SELECT m.id, m.text, m.created_at, u.username, u.avatar, u.deleted_at
                FROM table_chat_messages m JOIN users u ON u.id = m.user_id
                WHERE m.table_id = :t AND m.created_at >= :since
                ORDER BY m.created_at DESC, m.id DESC
                LIMIT :n
                """).param("t", tableId).param("since", Timestamp.from(since)).param("n", props.historySize())
                .query((rs, i) -> {
                    boolean deleted = rs.getTimestamp("deleted_at") != null;
                    return new ChatMessage(rs.getLong("id"), tableId,
                            deleted ? DELETED_PLAYER : rs.getString("username"), deleted ? null : avatar(rs),
                            rs.getString("text"), rs.getTimestamp("created_at").toInstant());
                })
                .list();
        return newestFirst.reversed();
    }

    /** Deletes messages older than {@code retention}. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT2M")
    public void purge() {
        Instant before = clock.instant().minus(props.retention());
        int deleted = jdbc.sql("DELETE FROM table_chat_messages WHERE created_at < :before")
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
                throw new IllegalActionException("Slow down: you can send " + props.burstMessages()
                        + " messages every " + props.burstWindow().toSeconds() + " seconds");
            }
            sends.addLast(now);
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

    private static Avatar avatar(ResultSet rs) throws SQLException {
        String value = rs.getString("avatar");
        return value == null ? null : Avatar.valueOf(value);
    }
}
