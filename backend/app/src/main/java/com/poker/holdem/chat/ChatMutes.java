package com.poker.holdem.chat;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Players someone muted in table chat. The app hides a muted player's messages and speech bubbles
 * for the player who muted them, at every table; the muted player isn't told. Deleted accounts
 * leave no mutes behind ({@link #forgetUser}). Accounts come from the {@link UserDirectory}; this
 * class only reads its own {@code chat_mutes} table.
 */
@Service
public class ChatMutes {

    private static final Logger log = LoggerFactory.getLogger(ChatMutes.class);
    public static final int MIN_SEARCH = 2;
    static final int MAX_RESULTS = 8;

    public record Muted(String username, Avatar avatar, Instant mutedAt) {}

    public record Found(String username, Avatar avatar, boolean muted) {}

    private final JdbcClient jdbc;
    private final UserDirectory users;
    private final Clock clock;
    private final ChatProperties props;

    public ChatMutes(JdbcClient jdbc, UserDirectory users, Clock clock, ChatProperties props) {
        this.jdbc = jdbc;
        this.users = users;
        this.clock = clock;
        this.props = props;
    }

    private record MuteRow(UUID mutedUserId, Instant mutedAt) {}

    /** The players you muted, most recent first. */
    public List<Muted> list(UUID me) {
        List<MuteRow> rows = jdbc.sql("SELECT muted_user_id, created_at FROM chat_mutes WHERE user_id = :me")
                .param("me", me)
                .query((rs, i) -> new MuteRow(rs.getObject("muted_user_id", UUID.class),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
        Map<UUID, DirectoryUser> found = users.findAllById(rows.stream().map(MuteRow::mutedUserId).toList());
        return rows.stream()
                .filter(r -> found.containsKey(r.mutedUserId()) && !found.get(r.mutedUserId()).deleted())
                .map(r -> {
                    DirectoryUser u = found.get(r.mutedUserId());
                    return new Muted(u.username(), avatar(u), r.mutedAt());
                })
                .sorted(Comparator.comparing(Muted::mutedAt).reversed()
                        .thenComparing(m -> m.username().toLowerCase(Locale.ROOT)))
                .toList();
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
        // One mute at a time per player, so two at once can't both pass the limit.
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))").param("key", "chat-mutes:" + me)
                .query((rs, i) -> 0).single();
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
        users.findByUsername(username).ifPresent(other -> {
            int removed = jdbc.sql("DELETE FROM chat_mutes WHERE user_id = :me AND muted_user_id = :other")
                    .param("me", me).param("other", other.id()).update();
            if (removed > 0) {
                log.info("Chat player unmuted: by={}", me);
            }
        });
    }

    /** Players whose username starts with {@code q} (2+ letters), not you, each with whether you muted them. */
    public List<Found> search(UUID me, String query) {
        String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (q.length() < MIN_SEARCH) {
            throw new InvalidFieldException("q", "Type at least " + MIN_SEARCH + " letters");
        }
        List<DirectoryUser> found = users.search(q, MAX_RESULTS, Set.of(me));
        if (found.isEmpty()) {
            return List.of();
        }
        Set<UUID> muted = new HashSet<>(jdbc.sql(
                        "SELECT muted_user_id FROM chat_mutes WHERE user_id = :me AND muted_user_id IN (:ids)")
                .param("me", me).param("ids", found.stream().map(DirectoryUser::id).toList())
                .query(UUID.class).list());
        return found.stream().map(u -> new Found(u.username(), avatar(u), muted.contains(u.id()))).toList();
    }

    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        forgetUser(event.userId());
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
        return users.findByUsername(username).map(DirectoryUser::id)
                .orElseThrow(() -> new NoSuchElementException(
                        "No player called " + (username == null ? "" : username.strip())));
    }

    private static Avatar avatar(DirectoryUser user) {
        return user.avatar() == null ? null : Avatar.valueOf(user.avatar());
    }
}
