package com.poker.holdem.coach;

import com.poker.holdem.table.practice.PracticeHandLog;
import io.github.sanathupadhya.users.AccountDeletedEvent;
import jakarta.annotation.PreDestroy;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps each player's own practice hands ({@code practice_hand_history}) for the Coach. A practice
 * table hands over each finished hand ({@link #record}); it waits in memory and is written in
 * batches ({@link #flush}), so a slow database never holds up a table. Hands are deleted after
 * {@link CoachProperties#practiceRetention()} ({@link #purge}) and with the account
 * ({@link #forgetUser}). The bots' anonymous copy ({@link PracticeHandLog}) is separate.
 */
@Service
@EnableConfigurationProperties(CoachProperties.class)
public class PracticeHandHistory {

    private static final Logger log = LoggerFactory.getLogger(PracticeHandHistory.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Row(UUID userId, Instant playedAt, long bigBlind, long net, String hand) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final CoachProperties props;
    private final Queue<Row> waiting = new ConcurrentLinkedQueue<>();
    private final AtomicInteger waitingCount = new AtomicInteger();
    private final AtomicLong dropped = new AtomicLong();

    public PracticeHandHistory(NamedParameterJdbcTemplate jdbc, JdbcClient jdbcClient, Clock clock,
                               CoachProperties props) {
        this.jdbc = jdbc;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
        this.props = props;
    }

    /** Queues a finished practice hand of {@code userId}'s to be saved. Cheap: called on the table's thread. */
    public void record(UUID userId, Instant playedAt, PracticeHandLog.StoredHand hand) {
        if (!props.savePracticeHands()) {
            return;
        }
        if (waitingCount.get() >= props.maxQueued()) {
            if (dropped.getAndIncrement() % 1000 == 0) {
                log.warn("Practice hand history full, dropping hands: waiting={} dropped={}", waitingCount.get(),
                        dropped.get());
            }
            return;
        }
        long net = hand.seats().stream().filter(PracticeHandLog.StoredSeat::human)
                .mapToLong(PracticeHandLog.StoredSeat::net).sum();
        waiting.add(new Row(userId, playedAt, hand.bigBlind(), net, JSON.writeValueAsString(hand)));
        waitingCount.incrementAndGet();
    }

    /** Writes the waiting hands. Returns how many were written. */
    @Scheduled(fixedDelayString = "${app.bot-learning.flush-interval:PT5S}", initialDelayString = "PT10S")
    public int flush() {
        List<Row> batch = new ArrayList<>();
        Row row;
        while (batch.size() < 500 && (row = waiting.poll()) != null) {
            batch.add(row);
        }
        if (batch.isEmpty()) {
            return 0;
        }
        waitingCount.addAndGet(-batch.size());
        SqlParameterSource[] params = batch.stream().map(r -> new MapSqlParameterSource()
                .addValue("userId", r.userId())
                .addValue("playedAt", Timestamp.from(r.playedAt()))
                .addValue("bigBlind", r.bigBlind())
                .addValue("net", r.net())
                .addValue("hand", r.hand())).toArray(SqlParameterSource[]::new);
        try {
            // Skips a player who deleted their account after the hand was queued.
            jdbc.batchUpdate("""
                    INSERT INTO practice_hand_history (user_id, played_at, big_blind, net_result, hand)
                    SELECT :userId, :playedAt, :bigBlind, :net, CAST(:hand AS jsonb)
                    WHERE EXISTS (SELECT 1 FROM users WHERE id = :userId AND deleted_at IS NULL)""", params);
        } catch (RuntimeException e) {
            log.warn("Practice hand history not saved: count={} error={}", batch.size(), e.toString());
            return 0;
        }
        return batch.size() + (waitingCount.get() > 0 ? flush() : 0);
    }

    /** Deletes practice hands older than the retention. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT4M")
    public void purge() {
        Instant before = clock.instant().minus(props.practiceRetention());
        int deleted = jdbcClient.sql("DELETE FROM practice_hand_history WHERE played_at < :before")
                .param("before", Timestamp.from(before)).update();
        if (deleted > 0) {
            log.info("Old practice hand history deleted: rows={} before={}", deleted, before);
        }
    }

    /** Removes the account's rows when it's deleted, in the deleting transaction. */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        forgetUser(event.userId());
    }

    /** Deletes all of a player's practice hands (account deletion). */
    public void forgetUser(UUID userId) {
        jdbcClient.sql("DELETE FROM practice_hand_history WHERE user_id = :userId").param("userId", userId).update();
    }

    @PreDestroy
    void flushAtShutdown() {
        try {
            flush();
        } catch (RuntimeException e) {
            log.debug("Practice hand history not saved at shutdown: error={}", e.toString());
        }
    }
}
