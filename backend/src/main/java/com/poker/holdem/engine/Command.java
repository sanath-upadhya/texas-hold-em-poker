package com.poker.holdem.engine;

import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import java.util.List;
import java.util.Objects;

/**
 * Everything that can change a table. The table actor feeds these to {@link TableEngine#apply}
 * one at a time; replaying the same commands on a fresh engine rebuilds the same table, because
 * the engine has no clock and no randomness of its own (the shuffled deck arrives in
 * {@link StartHand}).
 */
public sealed interface Command {

    record SitDown(String playerId, String name, int seat, long stack) implements Command {
        public SitDown {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(name, "name");
        }
    }

    /** Leaves the table with the whole stack. Not allowed while dealt into a running hand. */
    record StandUp(String playerId) implements Command {}

    /** Stops being dealt in from the next hand. */
    record SitOut(String playerId) implements Command {}

    record SitIn(String playerId) implements Command {}

    /** Starts the next hand with this deck, top card first (the caller shuffles it). */
    record StartHand(List<Card> deck) implements Command {
        public StartHand {
            deck = List.copyOf(deck);
        }
    }

    /**
     * A betting action by the player whose turn it is. {@code amount} is only used for
     * {@link ActionType#BET} and {@link ActionType#RAISE}: the player's total bet for this
     * street after the action ("raise to"). BET and RAISE are accepted for each other; the event
     * reports which it was. {@link ActionType#ALL_IN} calls or raises with the whole stack. Use 0
     * as the amount otherwise.
     */
    record Act(String playerId, ActionType type, long amount) implements Command {
        public Act {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(type, "type");
        }
    }

    /** The player's action clock ran out: they check if they can, otherwise fold. */
    record Timeout(String playerId) implements Command {}

    /**
     * Between hands: turns the player's cards from the hand that just ended face up. Only for a
     * player still in that hand at its end whose cards stayed hidden (they won without a showdown,
     * or mucked a losing hand), and only until the next hand starts.
     */
    record ShowCards(String playerId) implements Command {
        public ShowCards {
            Objects.requireNonNull(playerId, "playerId");
        }
    }
}
