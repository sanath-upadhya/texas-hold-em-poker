package com.poker.holdem.history;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandOutcome;
import com.poker.holdem.table.PublicTableProperties;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.PracticeHandLog;
import com.poker.holdem.table.practice.PracticeTables;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * A player's practice hands ({@code practice_hand_history}) in the hand history's shapes. Their ids
 * are minus the row id, like practice tables'. Bots are named by difficulty ("Hard bot"); their
 * cards show only if they showed them at showdown. Kept 90 days, so older ones are gone.
 */
@Component
public class PracticeHands {

    static final String TABLE_NAME = "Practice";
    private static final List<Avatar> BOT_AVATARS = List.of(Avatar.SHARK, Avatar.FOX, Avatar.OWL, Avatar.BEAR,
            Avatar.PANDA, Avatar.FROG, Avatar.CAT, Avatar.PENGUIN, Avatar.ACE, Avatar.DEALER);

    private record Row(long id, Instant playedAt, PracticeHandLog.StoredHand hand) {}

    private final JdbcClient jdbc;
    private final PublicTableProperties publicTables;

    public PracticeHands(JdbcClient jdbc, PublicTableProperties publicTables) {
        this.jdbc = jdbc;
        this.publicTables = publicTables;
    }

    /** The player's practice hands older than {@code beforeId} (a negative id, null for the newest), newest first. */
    public HandListResponse list(UUID userId, Long beforeId, int size) {
        int pageSize = Math.clamp(size, 1, HandHistoryService.MAX_PAGE_SIZE);
        long beforeRow = beforeId == null || beforeId >= 0 ? Long.MAX_VALUE : -beforeId;
        List<Row> rows = jdbc.sql("""
                SELECT id, played_at, hand::text FROM practice_hand_history
                WHERE user_id = :user AND id < :before ORDER BY id DESC LIMIT :limit""")
                .param("user", userId).param("before", beforeRow).param("limit", pageSize + 1)
                .query((rs, n) -> new Row(rs.getLong(1), rs.getTimestamp(2).toInstant(),
                        PracticeHandLog.parse(rs.getString(3))))
                .list();
        boolean hasMore = rows.size() > pageSize;
        List<HandSummaryResponse> hands = new ArrayList<>();
        for (Row r : hasMore ? rows.subList(0, pageSize) : rows) {
            PracticeHandLog.StoredHand h = r.hand();
            PracticeHandLog.StoredSeat me = human(h);
            if (me == null) {
                continue;
            }
            HandOutcome outcome = outcome(me);
            boolean atShowdown = outcome == HandOutcome.SHOWDOWN || outcome == HandOutcome.MUCKED;
            hands.add(new HandSummaryResponse(-r.id(), TABLE_NAME, false, true, h.smallBlind(), h.bigBlind(), 0,
                    r.playedAt(), cards(me), result(outcome, me.net()),
                    outcome == HandOutcome.FOLDED ? foldedOn(h).get(me.seat()) : null,
                    atShowdown ? handName(cards(me), h.board()) : null, pot(h), me.net()));
        }
        return new HandListResponse(hands, hasMore);
    }

    /** One practice hand (a negative id); 404 unless it's the player's. */
    public HandDetailResponse get(UUID userId, long handId) {
        long rowId = -handId;
        Row r = jdbc.sql("""
                SELECT id, played_at, hand::text FROM practice_hand_history WHERE id = :id AND user_id = :user""")
                .param("id", rowId).param("user", userId)
                .query((rs, n) -> new Row(rs.getLong(1), rs.getTimestamp(2).toInstant(),
                        PracticeHandLog.parse(rs.getString(3))))
                .optional().orElseThrow(() -> new NoSuchElementException("Hand not found"));
        PracticeHandLog.StoredHand h = r.hand();
        record Me(String username, Avatar avatar) {}
        Me me = jdbc.sql("SELECT username, avatar FROM users WHERE id = :id").param("id", userId)
                .query((rs, n) -> new Me(rs.getString(1), Avatar.valueOf(rs.getString(2)))).single();

        Map<Integer, BettingRound> folded = foldedOn(h);
        Map<Integer, String> positions = Positions.of(h.button(),
                h.seats().stream().map(PracticeHandLog.StoredSeat::seat).toList());
        Map<BotDifficulty, Integer> sameDifficulty = new HashMap<>();
        h.seats().stream().filter(s -> !s.human() && s.difficulty() != null)
                .forEach(s -> sameDifficulty.merge(s.difficulty(), 1, Integer::sum));
        List<HandPlayerResponse> players = new ArrayList<>();
        for (PracticeHandLog.StoredSeat s : h.seats()) {
            HandOutcome outcome = outcome(s);
            boolean showed = outcome == HandOutcome.SHOWDOWN;
            boolean visible = s.human() || showed;
            String name = s.human() ? me.username() : botName(s, sameDifficulty);
            players.add(new HandPlayerResponse(s.seat(), name,
                    s.human() ? me.avatar() : BOT_AVATARS.get(s.seat() % BOT_AVATARS.size()), false, s.human(),
                    positions.get(s.seat()), s.startingStack(), visible ? cards(s) : null, outcome,
                    folded.get(s.seat()),
                    visible && (showed || outcome == HandOutcome.MUCKED) ? handName(cards(s), h.board()) : null,
                    s.net()));
        }

        List<HandActionResponse> actions = h.actions().stream()
                .filter(a -> a.street() != null)
                .map(a -> new HandActionResponse(a.seat(), BettingRound.valueOf(a.street()),
                        HandActionType.valueOf(a.type()), a.amount(), a.streetTotal()))
                .toList();

        // Stored practice hands keep each seat's result, not the pots: one pot, won by whoever came out ahead.
        Map<Integer, Long> putIn = contributions(h);
        List<HandPotWinnerResponse> winners = new ArrayList<>();
        for (PracticeHandLog.StoredSeat s : h.seats()) {
            long won = s.net() + putIn.getOrDefault(s.seat(), 0L);
            if (won > 0) {
                winners.add(new HandPotWinnerResponse(s.seat(), won));
            }
        }
        long pot = pot(h);
        String speed = h.speed() == null ? null : PracticeTables.RELAXED.equals(h.speed()) ? "Relaxed"
                : publicTables.speed(h.speed()).map(PublicTableProperties.Speed::name).orElse(null);
        return new HandDetailResponse(handId, TABLE_NAME, false, true, 0, h.smallBlind(), h.bigBlind(), 0, speed,
                r.playedAt(), r.playedAt(), h.board() == null ? List.of() : h.board(), pot, players, actions,
                List.of(new HandPotResponse(0, pot, winners)),
                neighbour(userId, rowId, true).map(id -> -id).orElse(null),
                neighbour(userId, rowId, false).map(id -> -id).orElse(null));
    }

    private Optional<Long> neighbour(UUID userId, long rowId, boolean older) {
        return jdbc.sql(older
                        ? "SELECT MAX(id) FROM practice_hand_history WHERE user_id = :user AND id < :id"
                        : "SELECT MIN(id) FROM practice_hand_history WHERE user_id = :user AND id > :id")
                .param("user", userId).param("id", rowId).query(Long.class).optional();
    }

    private static String botName(PracticeHandLog.StoredSeat s, Map<BotDifficulty, Integer> sameDifficulty) {
        if (s.difficulty() == null) {
            return "Bot";
        }
        String d = s.difficulty().name();
        String name = d.charAt(0) + d.substring(1).toLowerCase(Locale.ROOT) + " bot";
        return sameDifficulty.getOrDefault(s.difficulty(), 0) > 1 ? name + " (seat " + (s.seat() + 1) + ")" : name;
    }

    private static PracticeHandLog.StoredSeat human(PracticeHandLog.StoredHand h) {
        return h.seats().stream().filter(PracticeHandLog.StoredSeat::human).findFirst().orElse(null);
    }

    private static HandOutcome outcome(PracticeHandLog.StoredSeat s) {
        return s.outcome() == null ? HandOutcome.FOLDED : HandOutcome.valueOf(s.outcome());
    }

    private static HandResult result(HandOutcome outcome, long net) {
        return switch (outcome) {
            case FOLDED -> HandResult.FOLDED;
            case WON_UNCONTESTED -> HandResult.WON;
            case SHOWDOWN, MUCKED -> net > 0 ? HandResult.WON_SHOWDOWN : net < 0 ? HandResult.LOST_SHOWDOWN
                    : HandResult.SPLIT;
        };
    }

    private static Map<Integer, BettingRound> foldedOn(PracticeHandLog.StoredHand h) {
        Map<Integer, BettingRound> folded = new HashMap<>();
        for (PracticeHandLog.StoredAction a : h.actions()) {
            if ("FOLD".equals(a.type()) && a.street() != null) {
                folded.put(a.seat(), BettingRound.valueOf(a.street()));
            }
        }
        return folded;
    }

    private static Map<Integer, Long> contributions(PracticeHandLog.StoredHand h) {
        Map<Integer, Long> putIn = new HashMap<>();
        for (PracticeHandLog.StoredAction a : h.actions()) {
            long amount = "RETURNED".equals(a.type()) ? -a.amount() : a.amount();
            putIn.merge(a.seat(), amount, Long::sum);
        }
        return putIn;
    }

    private static long pot(PracticeHandLog.StoredHand h) {
        return contributions(h).values().stream().mapToLong(Long::longValue).sum();
    }

    private static List<String> cards(PracticeHandLog.StoredSeat s) {
        return s.cards() == null ? List.of() : s.cards();
    }

    private static String handName(List<String> holeCards, List<String> board) {
        List<Card> cards = new ArrayList<>();
        holeCards.forEach(c -> cards.add(Card.fromCode(c)));
        if (board != null) {
            board.forEach(c -> cards.add(Card.fromCode(c)));
        }
        return holeCards.isEmpty() || cards.size() < HandEvaluator.MIN_CARDS ? null
                : HandNames.describe(HandEvaluator.evaluate(cards));
    }
}
