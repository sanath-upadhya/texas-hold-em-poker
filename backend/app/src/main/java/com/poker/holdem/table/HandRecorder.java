package com.poker.holdem.table;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandOutcome;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Collects a hand's events into a {@link HandRecord}. */
final class HandRecorder {

    private final long tableId;
    private final Map<Integer, TableEngine.SeatSnapshot> seatsAtStart = new HashMap<>();
    private final Instant startedAt;
    private int handNumber;
    private int buttonSeat;
    private List<Integer> dealtIn = List.of();
    private BettingRound street = BettingRound.PRE_FLOP;
    private List<Card> board = List.of();
    private final Map<Integer, List<Card>> holeCards = new HashMap<>();
    private final Set<Integer> folded = new HashSet<>();
    private final Map<Integer, HandRank> shown = new HashMap<>();
    private final Map<Integer, HandRank> mucked = new HashMap<>();
    private final List<HandRecord.ActionRecord> actions = new ArrayList<>();
    private final Map<Integer, Long> blindsPosted = new HashMap<>();
    private final List<HandRecord.PotRecord> pots = new ArrayList<>();
    private Map<Integer, Long> endStacks;

    HandRecorder(long tableId, TableEngine.Snapshot before, Instant startedAt) {
        this.tableId = tableId;
        this.startedAt = startedAt;
        before.seats().forEach(s -> seatsAtStart.put(s.seat(), s));
    }

    void on(TableEvent event) {
        switch (event) {
            case TableEvent.HandStarted e -> {
                handNumber = e.handNumber();
                buttonSeat = e.buttonSeat();
                dealtIn = e.seats();
            }
            case TableEvent.ForcedBetPosted e -> {
                HandActionType type = switch (e.type()) {
                    case ANTE -> HandActionType.ANTE;
                    case SMALL_BLIND -> HandActionType.SMALL_BLIND;
                    case BIG_BLIND -> HandActionType.BIG_BLIND;
                };
                // Antes are dead money; blinds count towards the player's bet this street.
                Long streetTotal = type == HandActionType.ANTE ? null : blindsPosted.merge(e.seat(), e.amount(), Long::sum);
                record(e.seat(), type, e.amount(), streetTotal);
            }
            case TableEvent.HoleCardsDealt e -> holeCards.put(e.seat(), e.cards());
            case TableEvent.ActionTaken e -> {
                if (e.type() == com.poker.holdem.model.ActionType.FOLD) {
                    folded.add(e.seat());
                }
                record(e.seat(), HandActionType.of(e.type()), e.added(), e.streetBet());
            }
            case TableEvent.UncalledBetReturned e -> record(e.seat(), HandActionType.RETURNED, e.amount(), null);
            case TableEvent.StreetDealt e -> {
                street = e.street();
                board = e.board();
            }
            case TableEvent.HandShown e -> shown.put(e.seat(), e.hand().rank());
            case TableEvent.HandMucked e -> {
                List<Card> seven = new ArrayList<>(holeCards.get(e.seat()));
                seven.addAll(board);
                mucked.put(e.seat(), HandEvaluator.evaluate(seven).rank());
            }
            case TableEvent.PotAwarded e -> pots.add(new HandRecord.PotRecord(pots.size(), e.amount(), e.winnings()));
            case TableEvent.HandEnded e -> endStacks = e.stacks();
            default -> {
                // seating and turn events don't go into the history
            }
        }
    }

    private void record(int seat, HandActionType type, long amount, Long streetTotal) {
        actions.add(new HandRecord.ActionRecord(
                seat, seatsAtStart.get(seat).playerId(), street, type, amount, streetTotal));
    }

    boolean isFinished() {
        return endStacks != null;
    }

    HandRecord finish(Instant endedAt, TableEngine.Snapshot after) {
        if (endStacks == null) {
            throw new IllegalStateException("Hand has not ended");
        }
        List<HandRecord.PlayerRecord> players = new ArrayList<>();
        for (int seat : dealtIn) {
            TableEngine.SeatSnapshot s = seatsAtStart.get(seat);
            HandOutcome outcome = shown.containsKey(seat) ? HandOutcome.SHOWDOWN
                    : mucked.containsKey(seat) ? HandOutcome.MUCKED
                    : folded.contains(seat) ? HandOutcome.FOLDED
                    : HandOutcome.WON_UNCONTESTED;
            HandRank rank = shown.containsKey(seat) ? shown.get(seat) : mucked.get(seat);
            players.add(new HandRecord.PlayerRecord(seat, s.playerId(), s.name(), s.stack(),
                    holeCards.getOrDefault(seat, List.of()), outcome, rank, shown.containsKey(seat),
                    endStacks.get(seat)));
        }
        return new HandRecord(tableId, handNumber, buttonSeat, startedAt, endedAt, board, players,
                List.copyOf(actions), List.copyOf(pots), after.seats());
    }
}
