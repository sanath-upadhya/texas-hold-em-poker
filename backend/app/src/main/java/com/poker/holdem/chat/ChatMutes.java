package com.poker.holdem.chat;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Players someone muted in table chat. The app hides a muted player's messages and speech bubbles
 * for the player who muted them, at every table; the muted player isn't told. Deleted accounts
 * leave no mutes behind ({@link #forgetUser}).
 */
@Service
public class ChatMutes {

    private static final Logger log = LoggerFactory.getLogger(ChatMutes.class);
    public static final int MIN_SEARCH = 2;
    static final int MAX_RESULTS = 8;

    public record Muted(String username, Avatar avatar, Instant mutedAt) {}

    public record Found(String username, Avatar avatar, boolean muted) {}

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ChatProperties props;

    public ChatMutes(JdbcClient jdbc, Clock clock, ChatProperties props) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
    }

    /** The players you muted, most recent first. */
    public List<Muted> list(UUID me) {
        return jdbc.sql("""
                SELECT u.username, u.avatar, m.created_at
                FROM chat_mutes m JOIN users u ON u.id = m.muted_user_id
                WHERE m.user_id = :me AND u.deleted_at IS NULL
                ORDER BY m.created_at DESC, lower(u.username)
                """).param("me", me)
                .query((rs, i) -> new Muted(rs.getString("username"), avatar(rs),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /**
     * Mutes a player by username (any case); muting again changes nothing.
     *
     * @throws NoSuchElementException if there's no such player
     * @throws InvalidFieldException if it's you
     * @throws IllegalActionException if you muted the most players allowed
     */
    @Transactional
    public void mute(UUID me, String username) {
        UUID other = find(username);
        if (other.equals(me)) {
            throw new InvalidFieldException("username", "You can't mute yourself");
        }
        jdbc.sql("SELECT id FROM users WHERE id = :me FOR UPDATE").param("me", me).query(UUID.class).optional();
        int count = jdbc.sql("SELECT count(*) FROM chat_mutes WHERE user_id = :me").param("me", me)
                .query(Integer.class).single();
        if (count >= props.maxMutes()) {
            throw new IllegalActionException("You've muted " + props.maxMutes()
                    + " players, the most allowed. Unmute someone first.");
        }
        int added = jdbc.sql("""
                INSERT INTO chat_mutes (user_id, muted_user_id, created_at) VALUES (:me, :other, :now)
                ON CONFLICT DO NOTHING
                """).param("me", me).param("other", other).param("now", Timestamp.from(clock.instant())).update();
        if (added > 0) {
            log.info("Chat player muted: by={} muted={}", me, other);
        }
    }

    /** Unmutes a player; unmuting someone who isn't muted changes nothing. */
    @Transactional
    public void unmute(UUID me, String username) {
        int removed = jdbc.sql("""
                DELETE FROM chat_mutes m USING users u
                WHERE m.user_id = :me AND m.muted_user_id = u.id AND lower(u.username) = lower(:n)
                """).param("me", me).param("n", username == null ? "" : username.strip()).update();
        if (removed > 0) {
            log.info("Chat player unmuted: by={}", me);
        }
    }

    /** Players whose username starts with {@code q} (2+ letters), not you, each with whether you muted them. */
    public List<Found> search(UUID me, String query) {
        String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (q.length() < MIN_SEARCH) {
            throw new InvalidFieldException("q", "Type at least " + MIN_SEARCH + " letters");
        }
        String like = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return jdbc.sql("""
                SELECT u.username, u.avatar, m.user_id IS NOT NULL AS muted
                FROM users u
                LEFT JOIN chat_mutes m ON m.user_id = :me AND m.muted_user_id = u.id
                WHERE lower(u.username) LIKE :like AND u.deleted_at IS NULL AND u.id <> :me
                ORDER BY (lower(u.username) = :q) DESC, length(u.username), lower(u.username)
                LIMIT :limit
                """).param("me", me).param("like", like).param("q", q).param("limit", MAX_RESULTS)
                .query((rs, i) -> new Found(rs.getString("username"), avatar(rs), rs.getBoolean("muted")))
                .list();
    }

    /** A deleted account's mutes go, both ways. */
    public void forgetUser(UUID userId) {
        int deleted = jdbc.sql("DELETE FROM chat_mutes WHERE user_id = :u OR muted_user_id = :u")
                .param("u", userId).update();
        if (deleted > 0) {
            log.info("Chat mutes removed with account: user={} rows={}", userId, deleted);
        }
    }

    private UUID find(String username) {
        String name = username == null ? "" : username.strip();
        return jdbc.sql("SELECT id FROM users WHERE lower(username) = lower(:n) AND deleted_at IS NULL")
                .param("n", name).query(UUID.class).optional()
                .orElseThrow(() -> new NoSuchElementException("No player called " + name));
    }

    private static Avatar avatar(ResultSet rs) throws SQLException {
        String value = rs.getString("avatar");
        return value == null ? null : Avatar.valueOf(value);
    }
}
