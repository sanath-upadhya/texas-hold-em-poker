package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.bots.PlayerProfile;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.PracticeHandLog;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Reads recent hands for tuning: how each difficulty did against people (practice hands where
 * every bot was that difficulty, so "Mix em up" tables count for none) and how people play
 * (practice and public/private table hands, as a {@link PlayerProfile}).
 */
@Service
public class HandStats {

    private static final Logger log = LoggerFactory.getLogger(HandStats.class);
    /** Most hands of each kind read per run, newest first. */
    static final int MAX_HANDS = 50_000;

    /** How a difficulty did against people. {@code peopleBbPer100} is null with no hands. */
    public record Result(int hands, Double peopleBbPer100) {}

    /** Every difficulty's result, plus the profile of how people played. */
    public record Week(Map<BotDifficulty, Result> results, PlayerProfile profile) {}

    private final JdbcClient jdbc;

    public HandStats(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Week since(Instant since) {
        Map<BotDifficulty, long[]> totals = new EnumMap<>(BotDifficulty.class); // [hands, net in big blinds x 1000]
        PlayerProfile.Builder people = new PlayerProfile.Builder();
        List<String> rows = jdbc.sql("""
                SELECT hand::text FROM bot_hands WHERE played_at >= :since ORDER BY played_at DESC LIMIT :max""")
                .param("since", Timestamp.from(since)).param("max", MAX_HANDS).query(String.class).list();
        int unreadable = 0;
        for (String row : rows) {
            PracticeHandLog.StoredHand hand;
            try {
                hand = PracticeHandLog.parse(row);
            } catch (RuntimeException e) {
                unreadable++;
                continue;
            }
            addPractice(hand, totals, people);
        }
        if (unreadable > 0) {
            log.warn("Practice hands could not be read: count={}", unreadable);
        }
        addTableHands(since, people);

        Map<BotDifficulty, Result> results = new EnumMap<>(BotDifficulty.class);
        for (BotDifficulty d : BotDifficulty.values()) {
            long[] t = totals.get(d);
            results.put(d, t == null ? new Result(0, null) : new Result((int) t[0], t[1] / 1000.0 * 100 / t[0]));
        }
        return new Week(results, people.build());
    }

    private static void addPractice(PracticeHandLog.StoredHand hand, Map<BotDifficulty, long[]> totals,
                                    PlayerProfile.Builder people) {
        if (hand.seats() == null || hand.bigBlind() <= 0) {
            return;
        }
        BotDifficulty only = null;
        boolean mixed = false;
        long humanNet = 0;
        for (PracticeHandLog.StoredSeat s : hand.seats()) {
            if (s.human()) {
                humanNet += s.net();
            } else if (only == null) {
                only = s.difficulty();
            } else if (only != s.difficulty()) {
                mixed = true;
            }
        }
        if (only != null && !mixed) {
            long[] t = totals.computeIfAbsent(only, k -> new long[2]);
            t[0]++;
            t[1] += Math.round(humanNet * 1000.0 / hand.bigBlind());
        }
        if (hand.actions() != null) {
            List<PlayerProfile.Action> actions = new ArrayList<>();
            for (PracticeHandLog.StoredAction a : hand.actions()) {
                actions.add(new PlayerProfile.Action(String.valueOf(a.seat()), a.street(), a.type(), a.streetTotal()));
            }
            String person = hand.seats().stream().filter(PracticeHandLog.StoredSeat::human)
                    .map(s -> String.valueOf(s.seat())).findFirst().orElse(null);
            if (person != null) {
                people.addHand(actions, Set.of(person));
            }
        }
    }

    /** Public and private table hands: everyone there is a person. */
    private void addTableHands(Instant since, PlayerProfile.Builder people) {
        record Row(long hand, String player, String street, String type, Long streetTotal) {}
        List<Row> rows = jdbc.sql("""
                SELECT a.hand_id, a.user_id::text AS player, a.betting_round, a.action_type, a.street_total
                FROM hand_actions a
                JOIN (SELECT id FROM hands WHERE started_at >= :since ORDER BY started_at DESC LIMIT :max) h
                  ON h.id = a.hand_id
                ORDER BY a.hand_id, a.sequence""")
                .param("since", Timestamp.from(since)).param("max", MAX_HANDS)
                .query((rs, n) -> new Row(rs.getLong("hand_id"), rs.getString("player"), rs.getString("betting_round"),
                        rs.getString("action_type"), (Long) rs.getObject("street_total")))
                .list();
        List<PlayerProfile.Action> actions = new ArrayList<>();
        Set<String> players = new HashSet<>();
        long current = -1;
        for (Row r : rows) {
            if (r.hand() != current) {
                if (!actions.isEmpty()) {
                    people.addHand(actions, players);
                }
                actions = new ArrayList<>();
                players = new HashSet<>();
                current = r.hand();
            }
            actions.add(new PlayerProfile.Action(r.player(), r.street(), r.type(), r.streetTotal()));
            players.add(r.player());
        }
        if (!actions.isEmpty()) {
            people.addHand(actions, players);
        }
    }
}
