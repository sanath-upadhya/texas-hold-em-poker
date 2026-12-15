package com.poker.holdem.model;

import java.util.List;
import java.util.Objects;

/**
 * The result of evaluating a player's best five-card hand.
 *
 * <p>{@code tiebreakers} lists the ranks that decide between two hands of the same
 * {@link HandRank}, most significant first. For example, two pair of kings and fives with a
 * nine kicker is {@code [KING, FIVE, NINE]}; a five-high straight is {@code [FIVE]}.
 * Hands are compared by category, then tiebreakers in order. Suits never break ties.
 */
public record EvaluatedHand(HandRank rank, List<Card> bestFive, List<Rank> tiebreakers)
        implements Comparable<EvaluatedHand> {

    public EvaluatedHand {
        Objects.requireNonNull(rank, "rank");
        bestFive = List.copyOf(bestFive);
        tiebreakers = List.copyOf(tiebreakers);
        if (bestFive.size() != 5) {
            throw new IllegalArgumentException("bestFive must contain exactly 5 cards");
        }
    }

    @Override
    public int compareTo(EvaluatedHand other) {
        int byRank = rank.compareTo(other.rank);
        if (byRank != 0) {
            return byRank;
        }
        int n = Math.min(tiebreakers.size(), other.tiebreakers.size());
        for (int i = 0; i < n; i++) {
            int c = tiebreakers.get(i).compareTo(other.tiebreakers.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(tiebreakers.size(), other.tiebreakers.size());
    }

    public boolean beats(EvaluatedHand other) {
        return compareTo(other) > 0;
    }

    public boolean ties(EvaluatedHand other) {
        return compareTo(other) == 0;
    }
}
