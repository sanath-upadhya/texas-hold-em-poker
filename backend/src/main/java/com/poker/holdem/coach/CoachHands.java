package com.poker.holdem.coach;

import com.poker.holdem.model.Card;
import com.poker.holdem.table.practice.PracticeHandLog;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Loads a player's hands for the Coach: real hands (public and private tables) from the hand
 * history tables, practice hands from {@code practice_hand_history}. Newest first, at most
 * {@link #MAX_HANDS} of each.
 */
@Component
public class CoachHands {

    private static final Logger log = LoggerFactory.getLogger(CoachHands.class);

    /** The most hands of each kind the Coach reads. */
    public static final int MAX_HANDS = 5000;
    private static final int CHUNK = 1000;

    private final JdbcClient jdbc;

    public CoachHands(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private record RealRow(long handId, Instant endedAt, long bigBlind, int button, String board, int seat,
                           String cards, String outcome, long net) {}

    /** The player's real hands that ended at or after {@code since}, newest first. */
    public List<CoachHand> real(UUID userId, Instant since) {
        List<RealRow> rows = jdbc.sql("""
                SELECT h.id, h.ended_at, h.big_blind, h.dealer_seat, h.board, hp.seat_index, hp.hole_cards,
                       hp.final_status, hp.net_result
                FROM hand_players hp JOIN hands h ON h.id = hp.hand_id
                WHERE hp.user_id = :user AND h.ended_at IS NOT NULL AND h.ended_at >= :since
                ORDER BY h.id DESC LIMIT :max""")
                .param("user", userId).param("since", Timestamp.from(since)).param("max", MAX_HANDS)
                .query((rs, n) -> new RealRow(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getLong(3),
                        rs.getInt(4), rs.getString(5), rs.getInt(6), rs.getString(7), rs.getString(8),
                        rs.getLong(9)))
                .list();
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Integer>> seats = new HashMap<>();
        Map<Long, List<CoachHand.Act>> actions = new HashMap<>();
        List<Long> ids = rows.stream().map(RealRow::handId).toList();
        for (int i = 0; i < ids.size(); i += CHUNK) {
            List<Long> chunk = ids.subList(i, Math.min(ids.size(), i + CHUNK));
            jdbc.sql("SELECT hand_id, seat_index FROM hand_players WHERE hand_id IN (:ids)")
                    .param("ids", chunk)
                    .query(rs -> {
                        seats.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getInt(2));
                    });
            jdbc.sql("""
                    SELECT a.hand_id, p.seat_index, a.betting_round, a.action_type, a.amount
                    FROM hand_actions a JOIN hand_players p ON p.hand_id = a.hand_id AND p.user_id = a.user_id
                    WHERE a.hand_id IN (:ids) ORDER BY a.hand_id, a.sequence""")
                    .param("ids", chunk)
                    .query(rs -> {
                        actions.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(
                                new CoachHand.Act(rs.getInt(2), rs.getString(3), rs.getString(4), rs.getLong(5)));
                    });
        }
        List<CoachHand> hands = new ArrayList<>(rows.size());
        for (RealRow r : rows) {
            hands.add(new CoachHand(r.handId(), false, r.endedAt(), r.bigBlind(), r.button(), r.seat(),
                    seats.getOrDefault(r.handId(), List.of(r.seat())), codes(r.cards()), codes(r.board()),
                    actions.getOrDefault(r.handId(), List.of()), r.outcome(), r.net()));
        }
        return hands;
    }

    /** The player's practice hands played at or after {@code since}, newest first. */
    public List<CoachHand> practice(UUID userId, Instant since) {
        List<CoachHand> hands = new ArrayList<>();
        jdbc.sql("""
                SELECT id, played_at, hand::text FROM practice_hand_history
                WHERE user_id = :user AND played_at >= :since
                ORDER BY played_at DESC, id DESC LIMIT :max""")
                .param("user", userId).param("since", Timestamp.from(since)).param("max", MAX_HANDS)
                .query(rs -> {
                    long id = rs.getLong(1);
                    try {
                        CoachHand hand = fromStored(-id, rs.getTimestamp(2).toInstant(),
                                PracticeHandLog.parse(rs.getString(3)));
                        if (hand != null) {
                            hands.add(hand);
                        }
                    } catch (RuntimeException e) {
                        log.debug("Practice hand skipped by the Coach: id={} error={}", id, e.toString());
                    }
                });
        return hands;
    }

    /** A stored practice hand as the Coach reads it; null if it has no human seat. */
    public static CoachHand fromStored(long id, Instant playedAt, PracticeHandLog.StoredHand hand) {
        PracticeHandLog.StoredSeat me = hand.seats().stream().filter(PracticeHandLog.StoredSeat::human)
                .findFirst().orElse(null);
        if (me == null) {
            return null;
        }
        List<CoachHand.Act> acts = hand.actions().stream()
                .map(a -> new CoachHand.Act(a.seat(), a.street(), a.type(), a.amount()))
                .toList();
        return new CoachHand(id, true, playedAt, hand.bigBlind(), hand.button(), me.seat(),
                hand.seats().stream().map(PracticeHandLog.StoredSeat::seat).toList(),
                me.cards() == null ? List.of() : me.cards(), hand.board() == null ? List.of() : hand.board(), acts,
                me.outcome(), me.net());
    }

    private static List<String> codes(String cards) {
        return cards == null || cards.isEmpty() ? List.of()
                : Card.fromCodes(cards).stream().map(Card::code).toList();
    }
}
