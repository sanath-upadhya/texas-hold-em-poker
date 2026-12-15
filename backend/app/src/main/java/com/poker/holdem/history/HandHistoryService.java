package com.poker.holdem.history;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.persistence.entity.HandActionEntity;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.HandOutcome;
import com.poker.holdem.persistence.entity.HandPlayerEntity;
import com.poker.holdem.persistence.entity.PotEntity;
import com.poker.holdem.persistence.entity.PotWinnerEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.HandPlayerRepository;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.table.PublicTableProperties;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads past hands for the players who played them. Hidden cards never leave here: a player sees
 * their own hole cards, and other players' only if those were shown (at showdown or after the hand).
 * Deleted accounts are named "Deleted player". Practice hands are {@link PracticeHands}.
 */
@Service
@Transactional(readOnly = true)
public class HandHistoryService {

    static final String DELETED_PLAYER = "Deleted player";
    static final int MAX_PAGE_SIZE = 50;

    private final HandRepository hands;
    private final HandPlayerRepository handPlayers;
    private final PublicTableProperties publicTables;

    public HandHistoryService(HandRepository hands, HandPlayerRepository handPlayers,
                              PublicTableProperties publicTables) {
        this.hands = hands;
        this.handPlayers = handPlayers;
        this.publicTables = publicTables;
    }

    /** The user's hands older than {@code beforeHandId} (null for the newest), newest first. */
    public HandListResponse list(UUID userId, Long beforeHandId, int size) {
        int pageSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        List<HandPlayerEntity> rows = handPlayers.findHistory(userId,
                beforeHandId == null ? Long.MAX_VALUE : beforeHandId, PageRequest.of(0, pageSize + 1));
        boolean hasMore = rows.size() > pageSize;
        List<HandPlayerEntity> page = hasMore ? rows.subList(0, pageSize) : rows;
        if (page.isEmpty()) {
            return new HandListResponse(List.of(), false);
        }

        List<Long> ids = page.stream().map(p -> p.getHand().getId()).toList();
        Map<Long, List<PotEntity>> potsByHand = new HashMap<>();
        for (PotEntity pot : hands.findPotsOfHands(ids)) {
            potsByHand.computeIfAbsent(pot.getHand().getId(), id -> new ArrayList<>()).add(pot);
        }
        Map<Long, BettingRound> foldedOn = new HashMap<>();
        for (Object[] row : hands.findFoldStreets(userId, ids)) {
            foldedOn.put((Long) row[0], (BettingRound) row[1]);
        }

        List<HandSummaryResponse> summaries = new ArrayList<>();
        for (HandPlayerEntity me : page) {
            HandEntity hand = me.getHand();
            List<PotEntity> pots = potsByHand.getOrDefault(hand.getId(), List.of());
            boolean atShowdown = me.getFinalStatus() == HandOutcome.SHOWDOWN
                    || me.getFinalStatus() == HandOutcome.MUCKED;
            summaries.add(new HandSummaryResponse(
                    hand.getId(),
                    hand.getTable().getName(),
                    hand.getTable().isPrivateTable(),
                    false,
                    hand.getSmallBlind(),
                    hand.getBigBlind(),
                    hand.getAnte(),
                    hand.getEndedAt(),
                    codes(me.getHoleCards()),
                    result(me, userId, pots),
                    me.getFinalStatus() == HandOutcome.FOLDED ? foldedOn.get(hand.getId()) : null,
                    atShowdown ? handName(me.getHoleCards(), hand.getBoard()) : null,
                    pots.stream().mapToLong(PotEntity::getAmount).sum(),
                    me.getNetResult()));
        }
        return new HandListResponse(summaries, hasMore);
    }

    public HandStatsResponse stats(UUID userId) {
        Object[] totals = handPlayers.totals(userId).getFirst();
        return new HandStatsResponse(((Number) totals[0]).longValue(), hands.countHandsWon(userId),
                ((Number) totals[1]).longValue());
    }

    /** One hand; 404 (as if it didn't exist) unless the user was dealt into it. */
    public HandDetailResponse get(UUID userId, long handId) {
        if (!handPlayers.existsByHandIdAndUserId(handId, userId)) {
            throw new NoSuchElementException("Hand not found");
        }
        HandEntity hand = hands.findById(handId).orElseThrow(() -> new NoSuchElementException("Hand not found"));

        Map<UUID, Integer> seatOf = new HashMap<>();
        hand.getPlayers().forEach(p -> seatOf.put(p.getUser().getId(), p.getSeatIndex()));
        Map<Integer, BettingRound> foldedOn = new HashMap<>();
        List<HandActionResponse> actions = new ArrayList<>();
        for (HandActionEntity a : hand.getActions()) {
            int seat = seatOf.get(a.getUser().getId());
            if (a.getActionType() == HandActionType.FOLD) {
                foldedOn.put(seat, a.getBettingRound());
            }
            actions.add(new HandActionResponse(seat, a.getBettingRound(), a.getActionType(), a.getAmount(),
                    a.getStreetTotal()));
        }

        Map<Integer, String> positions = Positions.of(hand.getDealerSeat(),
                hand.getPlayers().stream().map(HandPlayerEntity::getSeatIndex).toList());
        List<HandPlayerResponse> players = new ArrayList<>();
        for (HandPlayerEntity p : hand.getPlayers()) {
            UserEntity user = p.getUser();
            boolean you = user.getId().equals(userId);
            boolean deleted = user.getDeletedAt() != null;
            boolean visible = you || p.isCardsShown();
            boolean named = visible && (p.isCardsShown() || p.getFinalStatus() == HandOutcome.SHOWDOWN
                    || p.getFinalStatus() == HandOutcome.MUCKED);
            players.add(new HandPlayerResponse(
                    p.getSeatIndex(),
                    deleted ? DELETED_PLAYER : user.getUsername(),
                    deleted ? null : user.getAvatar(),
                    deleted,
                    you,
                    positions.get(p.getSeatIndex()),
                    p.getStartingStack(),
                    visible ? codes(p.getHoleCards()) : null,
                    p.getFinalStatus(),
                    foldedOn.get(p.getSeatIndex()),
                    named ? handName(p.getHoleCards(), hand.getBoard()) : null,
                    p.getNetResult()));
        }

        List<HandPotResponse> pots = new ArrayList<>();
        for (PotEntity pot : hand.getPots()) {
            List<HandPotWinnerResponse> winners = pot.getWinners().stream()
                    .map(w -> new HandPotWinnerResponse(seatOf.get(w.getUser().getId()), w.getAmountWon()))
                    .toList();
            pots.add(new HandPotResponse(pot.getPotIndex(), pot.getAmount(), winners));
        }

        String speed = hand.getTable().getSpeed() == null ? null
                : publicTables.speed(hand.getTable().getSpeed()).map(PublicTableProperties.Speed::name)
                        .orElse(com.poker.holdem.table.practice.PracticeTables.RELAXED.equals(hand.getTable().getSpeed())
                                ? "Relaxed" : null);
        return new HandDetailResponse(
                hand.getId(),
                hand.getTable().getName(),
                hand.getTable().isPrivateTable(),
                false,
                hand.getHandNumber(),
                hand.getSmallBlind(),
                hand.getBigBlind(),
                hand.getAnte(),
                speed,
                hand.getStartedAt(),
                hand.getEndedAt(),
                codes(hand.getBoard()),
                pots.stream().mapToLong(HandPotResponse::amount).sum(),
                players,
                actions,
                pots,
                handPlayers.findOlderHandId(userId, handId).orElse(null),
                handPlayers.findNewerHandId(userId, handId).orElse(null));
    }

    private static HandResult result(HandPlayerEntity me, UUID userId, List<PotEntity> pots) {
        return switch (me.getFinalStatus()) {
            case FOLDED -> HandResult.FOLDED;
            case WON_UNCONTESTED -> HandResult.WON;
            case SHOWDOWN, MUCKED -> {
                boolean won = false;
                boolean shared = false;
                for (PotEntity pot : pots) {
                    List<PotWinnerEntity> winners = pot.getWinners();
                    if (winners.stream().anyMatch(w -> w.getUser().getId().equals(userId))) {
                        won = true;
                        shared |= winners.size() > 1;
                    }
                }
                yield !won ? HandResult.LOST_SHOWDOWN : shared ? HandResult.SPLIT : HandResult.WON_SHOWDOWN;
            }
        };
    }

    private static String handName(String holeCards, String board) {
        if (holeCards == null) {
            return null;
        }
        List<Card> cards = new ArrayList<>(Card.fromCodes(holeCards));
        cards.addAll(Card.fromCodes(board));
        return cards.size() < HandEvaluator.MIN_CARDS ? null : HandNames.describe(HandEvaluator.evaluate(cards));
    }

    private static List<String> codes(String cards) {
        return cards == null ? List.of() : Card.fromCodes(cards).stream().map(Card::code).toList();
    }
}
