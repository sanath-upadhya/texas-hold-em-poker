package com.poker.holdem.table.bots;

import com.poker.holdem.model.Card;

/**
 * A fast hand scorer for the bots' equity simulations, which score millions of hands. Cards are
 * ints 0..51 ({@code rank * 4 + suit}, rank 0 = two .. 12 = ace). A higher score is a better
 * hand and equal scores tie, the same order as {@link com.poker.holdem.engine.HandEvaluator}
 * (which the table uses to settle real hands).
 */
final class HandScore {

    private static final int STRAIGHT_FLUSH = 8;
    private static final int QUADS = 7;
    private static final int FULL_HOUSE = 6;
    private static final int FLUSH = 5;
    private static final int STRAIGHT = 4;
    private static final int TRIPS = 3;
    private static final int TWO_PAIR = 2;
    private static final int PAIR = 1;
    private static final int HIGH_CARD = 0;

    private HandScore() {}

    static int encode(Card card) {
        return (card.rank().value() - 2) * 4 + card.suit().ordinal();
    }

    /** Scores the best five of the first {@code n} (5 to 7) cards. */
    static int score(int[] cards, int n) {
        int[] counts = new int[13];
        int[] suitMasks = new int[4];
        int[] suitCounts = new int[4];
        int rankMask = 0;
        for (int i = 0; i < n; i++) {
            int rank = cards[i] >> 2;
            int suit = cards[i] & 3;
            counts[rank]++;
            suitMasks[suit] |= 1 << rank;
            suitCounts[suit]++;
            rankMask |= 1 << rank;
        }

        for (int s = 0; s < 4; s++) {
            if (suitCounts[s] >= 5) {
                int top = straightTop(suitMasks[s]);
                if (top >= 0) {
                    return make(STRAIGHT_FLUSH, top);
                }
                return make(FLUSH, topRanks(suitMasks[s], 5));
            }
        }

        int quad = -1;
        int trips = -1;
        int secondTrips = -1;
        int pair = -1;
        int secondPair = -1;
        for (int r = 12; r >= 0; r--) {
            switch (counts[r]) {
                case 4 -> quad = r;
                case 3 -> {
                    if (trips < 0) {
                        trips = r;
                    } else if (secondTrips < 0) {
                        secondTrips = r;
                    }
                }
                case 2 -> {
                    if (pair < 0) {
                        pair = r;
                    } else if (secondPair < 0) {
                        secondPair = r;
                    }
                }
                default -> { }
            }
        }

        if (quad >= 0) {
            return make(QUADS, (quad << 4) | topRanks(rankMask & ~(1 << quad), 1));
        }
        if (trips >= 0 && (secondTrips >= 0 || pair >= 0)) {
            return make(FULL_HOUSE, (trips << 4) | Math.max(secondTrips, pair));
        }
        int straight = straightTop(rankMask);
        if (straight >= 0) {
            return make(STRAIGHT, straight);
        }
        if (trips >= 0) {
            return make(TRIPS, (trips << 8) | topRanks(rankMask & ~(1 << trips), 2));
        }
        if (pair >= 0 && secondPair >= 0) {
            int rest = rankMask & ~(1 << pair) & ~(1 << secondPair);
            return make(TWO_PAIR, (pair << 8) | (secondPair << 4) | topRanks(rest, 1));
        }
        if (pair >= 0) {
            return make(PAIR, (pair << 12) | topRanks(rankMask & ~(1 << pair), 3));
        }
        return make(HIGH_CARD, topRanks(rankMask, 5));
    }

    private static int make(int category, int kickers) {
        return (category << 20) | kickers;
    }

    /** The top rank of the best straight in {@code mask}, 3 for the wheel (A-2-3-4-5), or -1. */
    private static int straightTop(int mask) {
        for (int top = 12; top >= 4; top--) {
            int run = 0b11111 << (top - 4);
            if ((mask & run) == run) {
                return top;
            }
        }
        int wheel = (1 << 12) | 0b1111;
        return (mask & wheel) == wheel ? 3 : -1;
    }

    /** The highest {@code count} ranks set in {@code mask}, packed four bits each, highest first. */
    private static int topRanks(int mask, int count) {
        int packed = 0;
        int taken = 0;
        for (int r = 12; r >= 0 && taken < count; r--) {
            if ((mask & (1 << r)) != 0) {
                packed = (packed << 4) | r;
                taken++;
            }
        }
        return packed;
    }
}
