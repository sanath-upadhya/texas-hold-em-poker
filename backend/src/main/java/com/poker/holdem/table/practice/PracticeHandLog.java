package com.poker.holdem.table.practice;

import com.poker.holdem.model.Card;
import com.poker.holdem.table.HandRecord;
import com.poker.holdem.table.bots.BotBrain;
import jakarta.annotation.PreDestroy;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saves practice hands ({@code bot_hands}) for the bots to learn from. A table hands over each
 * finished hand ({@link #record}); it waits in memory and is written in batches
 * ({@link #flush}), so a slow database never holds up a table. Nothing saved says who the person
 * was (the player's own copy for the Coach is {@code coach.PracticeHandHistory}). Hands are deleted after {@link BotLearningProperties#retention()} ({@link #purge}).
 */
@Service
@EnableConfigurationProperties(BotLearningProperties.class)
public class PracticeHandLog {

    private static final Logger log = LoggerFactory.getLogger(PracticeHandLog.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** The layout of {@code bot_hands.hand}; bump it when the layout changes. */
    public static final int FORMAT = 1;

    /** A seated bot at the time of the hand. */
    public record BotSeat(BotDifficulty difficulty, int style, BotBrain brain, int paramsVersion) {}

    /** {@code bot_hands.hand}: one practice hand. */
    public record StoredHand(int format, long smallBlind, long bigBlind, String speed, int button, List<String> board,
                             List<StoredSeat> seats, List<StoredAction> actions) {}

    /**
     * A seat in a stored hand: the person ({@code human}) or a bot, with its setup. {@code handRank}
     * is set only for seats that reached showdown.
     */
    public record StoredSeat(int seat, boolean human, BotDifficulty difficulty, Integer style, BotBrain brain,
                             Integer paramsVersion, long startingStack, long endingStack, List<String> cards,
                             String outcome, String handRank) {

        public long net() {
            return endingStack - startingStack;
        }
    }

    /** An action as {@code hand_actions} has it: {@code streetTotal} is the "raise to" amount. */
    public record StoredAction(int seat, String street, String type, long amount, Long streetTotal) {}

    private record Row(Instant playedAt, long bigBlind, int players, long humanNet, String hand) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final BotLearningProperties props;
    private final Queue<Row> waiting = new ConcurrentLinkedQueue<>();
    private final AtomicInteger waitingCount = new AtomicInteger();
    private final AtomicLong dropped = new AtomicLong();

    public PracticeHandLog(NamedParameterJdbcTemplate jdbc, JdbcClient jdbcClient, Clock clock,
                           BotLearningProperties props) {
        this.jdbc = jdbc;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
        this.props = props;
    }

    public BotLearningProperties properties() {
        return props;
    }

    /**
     * Queues a finished practice hand to be saved. {@code bots} maps each bot's player id to its
     * setup; every other seat is the person. Cheap: called on the table's thread.
     */
    public void record(HandRecord hand, long smallBlind, long bigBlind, String speed, Map<String, BotSeat> bots) {
        if (hand.players().size() < 2) {
            return;
        }
        record(stored(hand, smallBlind, bigBlind, speed, bots), hand.endedAt());
    }

    /** Queues an already converted practice hand to be saved. */
    public void record(StoredHand stored, Instant playedAt) {
        if (!props.recordHands() || stored.seats().size() < 2) {
            return;
        }
        if (waitingCount.get() >= props.maxQueued()) {
            if (dropped.getAndIncrement() % 1000 == 0) {
                log.warn("Practice hand log full, dropping hands: waiting={} dropped={}", waitingCount.get(),
                        dropped.get());
            }
            return;
        }
        long humanNet = stored.seats().stream().filter(StoredSeat::human).mapToLong(StoredSeat::net).sum();
        waiting.add(new Row(playedAt, stored.bigBlind(), stored.seats().size(), humanNet,
                JSON.writeValueAsString(stored)));
        waitingCount.incrementAndGet();
    }

    /**
     * A finished practice hand in the stored layout. {@code bots} maps each bot's player id to its
     * setup; every other seat is the person, marked {@code human} without who they are.
     */
    public static StoredHand stored(HandRecord hand, long smallBlind, long bigBlind, String speed,
                                    Map<String, BotSeat> bots) {
        List<StoredSeat> seats = new ArrayList<>();
        for (HandRecord.PlayerRecord p : hand.players()) {
            BotSeat bot = bots.get(p.playerId());
            seats.add(new StoredSeat(p.seat(), bot == null,
                    bot == null ? null : bot.difficulty(), bot == null ? null : bot.style(),
                    bot == null ? null : bot.brain(), bot == null ? null : bot.paramsVersion(),
                    p.startingStack(), p.endingStack(), codes(p.holeCards()),
                    p.outcome() == null ? null : p.outcome().name(),
                    p.handRank() == null ? null : p.handRank().name()));
        }
        List<StoredAction> actions = hand.actions().stream()
                .map(a -> new StoredAction(a.seat(), a.street() == null ? null : a.street().name(), a.type().name(),
                        a.amount(), a.streetTotal()))
                .toList();
        return new StoredHand(FORMAT, smallBlind, bigBlind, speed, hand.buttonSeat(), codes(hand.board()), seats,
                actions);
    }

    private static List<String> codes(List<Card> cards) {
        return cards == null ? List.of() : cards.stream().map(Card::code).toList();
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
                .addValue("playedAt", Timestamp.from(r.playedAt()))
                .addValue("bigBlind", r.bigBlind())
                .addValue("players", r.players())
                .addValue("humanNet", r.humanNet())
                .addValue("hand", r.hand())).toArray(SqlParameterSource[]::new);
        try {
            jdbc.batchUpdate("""
                    INSERT INTO bot_hands (played_at, big_blind, players, human_net, hand)
                    VALUES (:playedAt, :bigBlind, :players, :humanNet, CAST(:hand AS jsonb))""", params);
        } catch (RuntimeException e) {
            log.warn("Practice hands not saved: count={} error={}", batch.size(), e.toString());
            return 0;
        }
        return batch.size() + (waitingCount.get() > 0 ? flush() : 0);
    }

    /** Deletes saved hands older than the retention. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT3M")
    public void purge() {
        Instant before = clock.instant().minus(props.retention());
        int deleted = jdbcClient.sql("DELETE FROM bot_hands WHERE played_at < :before")
                .param("before", Timestamp.from(before)).update();
        if (deleted > 0) {
            log.info("Old practice hands deleted: rows={} before={}", deleted, before);
        }
    }

    /** Reads a stored hand back. */
    public static StoredHand parse(String json) {
        return JSON.readValue(json, StoredHand.class);
    }

    @PreDestroy
    void flushAtShutdown() {
        try {
            flush();
        } catch (RuntimeException e) {
            log.debug("Practice hands not saved at shutdown: error={}", e.toString());
        }
    }
}
