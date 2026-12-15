package com.poker.holdem.engine;

import com.poker.holdem.model.Card;
import com.poker.holdem.model.EvaluatedHand;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.model.Rank;
import com.poker.holdem.model.Suit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Finds the best five-card poker hand among five to seven cards (two hole cards plus the board).
 *
 * <p>It works directly on rank and suit counts instead of trying all 21 five-card subsets, so it
 * is cheap enough for bots and simulations to call often. The result's {@code tiebreakers} follow
 * the rules in {@link EvaluatedHand}: straights are ranked by their top card (a five-high
 * straight, the "wheel", by {@link Rank#FIVE}), every other category by its grouped ranks first
 * and then its kickers.
 *
 * <p>Pure and thread-safe: no state, no Spring.
 */
public final class HandEvaluator {

    public static final int MIN_CARDS = 5;
    public static final int MAX_CARDS = 7;

    private static final Rank[] RANKS = Rank.values();
    private static final Comparator<Card> HIGH_FIRST =
            Comparator.comparing(Card::rank).reversed().thenComparing(Card::suit);

    private HandEvaluator() {}

    /** Evaluates cards given as codes, e.g. {@code evaluate("AsKs", "QsJsTs2d3c")}. */
    public static EvaluatedHand evaluate(String... codes) {
        List<Card> cards = new ArrayList<>();
        for (String c : codes) {
            cards.addAll(Card.fromCodes(c));
        }
        return evaluate(cards);
    }

    public static EvaluatedHand evaluate(Collection<Card> cards) {
        Objects.requireNonNull(cards, "cards");
        if (cards.size() < MIN_CARDS || cards.size() > MAX_CARDS) {
            throw new IllegalArgumentException(
                    "Need " + MIN_CARDS + " to " + MAX_CARDS + " cards, got " + cards.size());
        }
        if (new HashSet<>(cards).size() != cards.size()) {
            throw new IllegalArgumentException("Duplicate card in " + cards);
        }

        List<Card> sorted = new ArrayList<>(cards);
        sorted.sort(HIGH_FIRST);

        // byRank[r] = cards of rank r, highest suit first; bySuit[s] = cards of suit s, high first.
        @SuppressWarnings("unchecked")
        List<Card>[] byRank = new List[RANKS.length];
        @SuppressWarnings("unchecked")
        List<Card>[] bySuit = new List[Suit.values().length];
        for (int i = 0; i < byRank.length; i++) {
            byRank[i] = new ArrayList<>(4);
        }
        for (int i = 0; i < bySuit.length; i++) {
            bySuit[i] = new ArrayList<>(7);
        }
        for (Card c : sorted) {
            byRank[c.rank().ordinal()].add(c);
            bySuit[c.suit().ordinal()].add(c);
        }

        // At most one suit can hold five of seven cards.
        List<Card> flush = null;
        for (List<Card> suited : bySuit) {
            if (suited.size() >= 5) {
                flush = suited;
            }
        }

        if (flush != null) {
            List<Card> straightFlush = findStraight(flush);
            if (straightFlush != null) {
                Rank high = straightHigh(straightFlush);
                HandRank rank = high == Rank.ACE ? HandRank.ROYAL_FLUSH : HandRank.STRAIGHT_FLUSH;
                return new EvaluatedHand(rank, straightFlush, List.of(high));
            }
        }

        Rank quads = highestWithCount(byRank, 4, null);
        if (quads != null) {
            List<Card> best = new ArrayList<>(byRank[quads.ordinal()]);
            Card kicker = firstNotOfRanks(sorted, List.of(quads));
            best.add(kicker);
            return new EvaluatedHand(HandRank.FOUR_OF_A_KIND, best, List.of(quads, kicker.rank()));
        }

        Rank trips = highestWithCount(byRank, 3, null);
        if (trips != null) {
            Rank pair = highestWithCount(byRank, 2, trips);
            if (pair != null) {
                List<Card> best = new ArrayList<>(byRank[trips.ordinal()].subList(0, 3));
                best.addAll(byRank[pair.ordinal()].subList(0, 2));
                return new EvaluatedHand(HandRank.FULL_HOUSE, best, List.of(trips, pair));
            }
        }

        if (flush != null) {
            List<Card> best = flush.subList(0, 5);
            return new EvaluatedHand(HandRank.FLUSH, best, ranksOf(best));
        }

        List<Card> straight = findStraight(sorted);
        if (straight != null) {
            return new EvaluatedHand(HandRank.STRAIGHT, straight, List.of(straightHigh(straight)));
        }

        if (trips != null) {
            return grouped(HandRank.THREE_OF_A_KIND, sorted, byRank, List.of(trips));
        }

        Rank highPair = highestWithCount(byRank, 2, null);
        if (highPair != null) {
            Rank lowPair = highestWithCount(byRank, 2, highPair);
            if (lowPair != null) {
                return grouped(HandRank.TWO_PAIR, sorted, byRank, List.of(highPair, lowPair));
            }
            return grouped(HandRank.ONE_PAIR, sorted, byRank, List.of(highPair));
        }

        List<Card> best = sorted.subList(0, 5);
        return new EvaluatedHand(HandRank.HIGH_CARD, best, ranksOf(best));
    }

    /** Groups (pairs or trips, highest first) followed by the highest kickers to make five cards. */
    private static EvaluatedHand grouped(
            HandRank rank, List<Card> sorted, List<Card>[] byRank, List<Rank> groups) {
        int groupSize = rank == HandRank.THREE_OF_A_KIND ? 3 : 2;
        List<Card> best = new ArrayList<>(5);
        List<Rank> tiebreakers = new ArrayList<>(groups);
        for (Rank g : groups) {
            best.addAll(byRank[g.ordinal()].subList(0, groupSize));
        }
        for (Card c : sorted) {
            if (best.size() == 5) {
                break;
            }
            if (!groups.contains(c.rank())) {
                best.add(c);
                tiebreakers.add(c.rank());
            }
        }
        return new EvaluatedHand(rank, best, tiebreakers);
    }

    /** Highest rank with at least {@code count} cards, skipping {@code except}; null if none. */
    private static Rank highestWithCount(List<Card>[] byRank, int count, Rank except) {
        for (int r = RANKS.length - 1; r >= 0; r--) {
            if (RANKS[r] != except && byRank[r].size() >= count) {
                return RANKS[r];
            }
        }
        return null;
    }

    private static Card firstNotOfRanks(List<Card> sorted, List<Rank> excluded) {
        for (Card c : sorted) {
            if (!excluded.contains(c.rank())) {
                return c;
            }
        }
        throw new IllegalStateException("No kicker in " + sorted);
    }

    /**
     * The highest five-card straight in {@code cards} (sorted high first), as five cards from the
     * top down (a wheel ends with the ace), or null if there is none.
     */
    private static List<Card> findStraight(List<Card> cards) {
        Card[] top = new Card[RANKS.length]; // highest card of each rank present
        for (Card c : cards) {
            int r = c.rank().ordinal();
            if (top[r] == null) {
                top[r] = c;
            }
        }
        for (int high = RANKS.length - 1; high >= Rank.SIX.ordinal(); high--) {
            if (top[high] != null && top[high - 1] != null && top[high - 2] != null
                    && top[high - 3] != null && top[high - 4] != null) {
                return List.of(top[high], top[high - 1], top[high - 2], top[high - 3], top[high - 4]);
            }
        }
        int ace = Rank.ACE.ordinal();
        if (top[ace] != null && top[0] != null && top[1] != null && top[2] != null && top[3] != null) {
            return List.of(top[3], top[2], top[1], top[0], top[ace]);
        }
        return null;
    }

    private static Rank straightHigh(List<Card> straight) {
        return straight.get(0).rank();
    }

    private static List<Rank> ranksOf(List<Card> cards) {
        return cards.stream().map(Card::rank).toList();
    }
}
