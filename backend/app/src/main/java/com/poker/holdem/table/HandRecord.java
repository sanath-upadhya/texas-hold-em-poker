package com.poker.holdem.table;

import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandOutcome;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** A finished hand, ready to be written to the hand history tables. */
public record HandRecord(
        long tableId,
        int handNumber,
        int buttonSeat,
        Instant startedAt,
        Instant endedAt,
        List<Card> board,
        List<PlayerRecord> players,
        List<ActionRecord> actions,
        List<PotRecord> pots,
        List<TableEngine.SeatSnapshot> seatsAfter) {

    /**
     * {@code handRank} is null unless the player reached showdown (showed or mucked).
     * {@code cardsShown} is true if the other players saw the hole cards at showdown; a player can
     * still show them after the hand ({@link TablePersistence#cardsShown}).
     */
    public record PlayerRecord(
            int seat, String playerId, String name, long startingStack, List<Card> holeCards,
            HandOutcome outcome, HandRank handRank, boolean cardsShown, long endingStack) {

        public long netResult() {
            return endingStack - startingStack;
        }
    }

    /**
     * {@code amount} is the chips this action put in (or, for {@code RETURNED}, got back);
     * {@code streetTotal} is the player's bet this street afterwards, null for antes and returns.
     */
    public record ActionRecord(
            int seat, String playerId, BettingRound street, HandActionType type, long amount, Long streetTotal) {}

    /** {@code winnings} maps seat to chips won. */
    public record PotRecord(int index, long amount, Map<Integer, Long> winnings) {}

    public long totalPot() {
        return pots.stream().mapToLong(PotRecord::amount).sum();
    }
}
