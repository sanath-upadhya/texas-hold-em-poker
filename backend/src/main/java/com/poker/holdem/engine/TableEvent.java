package com.poker.holdem.engine;

import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.EvaluatedHand;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Facts the engine reports after a command, in order. Most are public; {@link HoleCardsDealt} is
 * only for the seat it names ({@link #privateToSeat()}), so the server must filter events per
 * player before sending them.
 */
public sealed interface TableEvent {

    /** The seat that may see this event, or empty if everyone may. */
    default OptionalInt privateToSeat() {
        return OptionalInt.empty();
    }

    record PlayerSatDown(int seat, String playerId, String name, long stack) implements TableEvent {}

    record PlayerStoodUp(int seat, String playerId, long stack) implements TableEvent {}

    record PlayerSatOut(int seat) implements TableEvent {}

    record PlayerSatIn(int seat) implements TableEvent {}

    /** {@code seats} are the seats dealt in, starting left of the button. */
    record HandStarted(int handNumber, int buttonSeat, List<Integer> seats) implements TableEvent {}

    enum ForcedBet { ANTE, SMALL_BLIND, BIG_BLIND }

    record ForcedBetPosted(int seat, ForcedBet type, long amount, boolean allIn) implements TableEvent {}

    record HoleCardsDealt(int seat, List<Card> cards) implements TableEvent {
        @Override
        public OptionalInt privateToSeat() {
            return OptionalInt.of(seat);
        }
    }

    /** It is {@code legal.seat()}'s turn. */
    record ActionRequired(LegalActions legal) implements TableEvent {}

    /**
     * {@code type} is what happened (a call that used the whole stack is reported as ALL_IN);
     * {@code added} is the chips put in by this action, {@code streetBet} the player's total bet
     * this street afterwards.
     */
    record ActionTaken(int seat, ActionType type, long added, long streetBet, long stackAfter)
            implements TableEvent {}

    /** Part of a bet nobody called goes back to the player who made it. */
    record UncalledBetReturned(int seat, long amount) implements TableEvent {}

    record StreetDealt(BettingRound street, List<Card> cards, List<Card> board) implements TableEvent {}

    /** A player's cards turned face up at showdown. */
    record HandShown(int seat, List<Card> cards, EvaluatedHand hand) implements TableEvent {}

    /** A player at showdown who could not win any pot threw their cards away unseen. */
    record HandMucked(int seat) implements TableEvent {}

    /**
     * After a hand: a player chose to show the cards nobody saw ({@link Command.ShowCards}).
     * {@code hand} is the best hand with the board as it ended, or null if fewer than three board
     * cards were dealt.
     */
    record CardsShown(int handNumber, int seat, List<Card> cards, EvaluatedHand hand) implements TableEvent {}

    /** Pot 0 is the main pot. {@code winnings} maps seat to chips won from this pot. */
    record PotAwarded(int potIndex, long amount, List<Integer> eligibleSeats, Map<Integer, Long> winnings)
            implements TableEvent {}

    /** {@code stacks} maps every seat dealt in to its stack after the hand. */
    record HandEnded(int handNumber, Map<Integer, Long> stacks) implements TableEvent {}
}
