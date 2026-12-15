package com.poker.holdem.history;

import com.poker.holdem.model.EvaluatedHand;
import com.poker.holdem.model.Rank;
import java.util.List;

/** Names a made hand the way players say it: "Pair of Kings", "Kings full of Sevens". */
final class HandNames {

    private HandNames() {
    }

    static String describe(EvaluatedHand hand) {
        List<Rank> t = hand.tiebreakers();
        return switch (hand.rank()) {
            case HIGH_CARD -> "High card, " + one(t.get(0));
            case ONE_PAIR -> "Pair of " + many(t.get(0));
            case TWO_PAIR -> "Two pair, " + many(t.get(0)) + " and " + many(t.get(1));
            case THREE_OF_A_KIND -> "Three of a kind, " + many(t.get(0));
            case STRAIGHT -> "Straight, " + one(t.get(0)) + " high";
            case FLUSH -> "Flush, " + one(t.get(0)) + " high";
            case FULL_HOUSE -> "Full house, " + many(t.get(0)) + " full of " + many(t.get(1));
            case FOUR_OF_A_KIND -> "Four of a kind, " + many(t.get(0));
            case STRAIGHT_FLUSH -> "Straight flush, " + one(t.get(0)) + " high";
            case ROYAL_FLUSH -> "Royal flush";
        };
    }

    private static String one(Rank rank) {
        return switch (rank) {
            case TWO -> "Two";
            case THREE -> "Three";
            case FOUR -> "Four";
            case FIVE -> "Five";
            case SIX -> "Six";
            case SEVEN -> "Seven";
            case EIGHT -> "Eight";
            case NINE -> "Nine";
            case TEN -> "Ten";
            case JACK -> "Jack";
            case QUEEN -> "Queen";
            case KING -> "King";
            case ACE -> "Ace";
        };
    }

    private static String many(Rank rank) {
        return rank == Rank.SIX ? "Sixes" : one(rank) + "s";
    }
}
