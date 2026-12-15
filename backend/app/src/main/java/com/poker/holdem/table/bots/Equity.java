package com.poker.holdem.table.bots;

import com.poker.holdem.model.Card;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Estimates a hand's equity, its share of the pot if every hand went to showdown, by dealing the
 * unknown cards at random many times. Opponents can be given a range: a fraction of the weakest
 * starting hands they wouldn't still hold (0 = any two cards, 0.6 = only the best 40%), and after
 * the flop a fraction of the hands that are weakest on the board as it is now (someone who bets
 * the turn rarely has nothing).
 */
final class Equity {

    /** Strength of every starting hand, 0 (worst) to 1 (best), indexed by the two card ints. */
    private static final double[][] STARTING = startingPercentiles();

    private Equity() {}

    /**
     * Equity against {@code ranges.length} opponents. {@code ranges[i]} is the fraction of the
     * weakest starting hands opponent {@code i} is assumed not to hold.
     */
    static double estimate(List<Card> hole, List<Card> board, double[] ranges, int samples, Random random) {
        return estimate(hole, board, ranges, new double[ranges.length], samples, random);
    }

    /**
     * Like {@link #estimate(List, List, double[], int, Random)}; after the flop, opponent {@code i}
     * also doesn't hold the {@code boardRanges[i]} fraction of hands that are weakest with the board
     * dealt so far.
     */
    static double estimate(List<Card> hole, List<Card> board, double[] ranges, double[] boardRanges, int samples,
                           Random random) {
        int opponents = ranges.length;
        if (opponents == 0) {
            return 1.0;
        }
        int[] mine = new int[7];
        boolean[] used = new boolean[52];
        int known = 0;
        for (Card c : hole) {
            mine[known++] = HandScore.encode(c);
        }
        for (Card c : board) {
            mine[known++] = HandScore.encode(c);
        }
        for (int i = 0; i < known; i++) {
            used[mine[i]] = true;
        }
        int boardKnown = board.size();

        int[] deck = new int[52];
        int deckSize = 0;
        for (int c = 0; c < 52; c++) {
            if (!used[c]) {
                deck[deckSize++] = c;
            }
        }

        int[][] boardHands = new int[opponents][];
        for (int o = 0; o < opponents; o++) {
            if (boardKnown >= 3 && boardRanges[o] > 0) {
                boardHands[o] = handsOnBoard(deck, deckSize, mine, boardKnown, ranges[o], boardRanges[o]);
            }
        }

        int[] opp = new int[opponents * 2];
        int[] theirs = new int[7];
        boolean[] taken = new boolean[52];
        double total = 0;
        for (int s = 0; s < samples; s++) {
            Arrays.fill(taken, false);
            for (int o = 0; o < opponents; o++) {
                if (boardHands[o] != null) {
                    dealFrom(boardHands[o], deck, deckSize, taken, ranges[o], random, opp, o * 2);
                } else {
                    dealInRange(deck, deckSize, taken, ranges[o], random, opp, o * 2);
                }
            }
            // The rest of the board.
            for (int b = boardKnown; b < 5; b++) {
                mine[2 + b] = drawFree(deck, deckSize, taken, random);
            }
            int myScore = HandScore.score(mine, 7);
            int best = myScore;
            int ties = 1;
            boolean lost = false;
            for (int o = 0; o < opponents && !lost; o++) {
                theirs[0] = opp[o * 2];
                theirs[1] = opp[o * 2 + 1];
                System.arraycopy(mine, 2, theirs, 2, 5);
                int score = HandScore.score(theirs, 7);
                if (score > best) {
                    lost = true;
                } else if (score == best) {
                    ties++;
                }
            }
            if (!lost) {
                total += 1.0 / ties;
            }
        }
        return total / samples;
    }

    /** Where a starting hand sits among all 1,326: 0 the worst, 1 the best. */
    static double startingStrength(Card a, Card b) {
        return STARTING[HandScore.encode(a)][HandScore.encode(b)];
    }

    private static void dealInRange(int[] deck, int deckSize, boolean[] taken, double range, Random random,
                                    int[] out, int at) {
        // Draw until the hand is in range; give up after a few tries so a tight range can't stall.
        for (int attempt = 0; ; attempt++) {
            int a = drawFree(deck, deckSize, taken, random);
            int b = drawFree(deck, deckSize, taken, random);
            if (range <= 0 || STARTING[a][b] >= range || attempt >= 30) {
                out[at] = a;
                out[at + 1] = b;
                return;
            }
            taken[a] = false;
            taken[b] = false;
        }
    }

    /**
     * The hands (pairs of card ints, flattened) an opponent may hold: in their starting range, and
     * not among the {@code boardRange} fraction weakest with the board dealt so far.
     */
    private static int[] handsOnBoard(int[] deck, int deckSize, int[] mine, int boardKnown, double range,
                                      double boardRange) {
        int[] cards = new int[2 + boardKnown];
        System.arraycopy(mine, 2, cards, 2, boardKnown);
        int n = 0;
        int[] pairs = new int[deckSize * (deckSize - 1)];
        int[] scores = new int[deckSize * (deckSize - 1) / 2];
        for (int i = 0; i < deckSize; i++) {
            for (int j = i + 1; j < deckSize; j++) {
                int a = deck[i];
                int b = deck[j];
                if (range > 0 && STARTING[a][b] < range) {
                    continue;
                }
                cards[0] = a;
                cards[1] = b;
                scores[n] = HandScore.score(cards, cards.length);
                pairs[2 * n] = a;
                pairs[2 * n + 1] = b;
                n++;
            }
        }
        if (n == 0) {
            return null;
        }
        int[] sorted = Arrays.copyOf(scores, n);
        Arrays.sort(sorted);
        int floor = sorted[Math.min(n - 1, (int) Math.floor(boardRange * n))];
        int kept = 0;
        int[] out = new int[2 * n];
        for (int k = 0; k < n; k++) {
            if (scores[k] >= floor) {
                out[2 * kept] = pairs[2 * k];
                out[2 * kept + 1] = pairs[2 * k + 1];
                kept++;
            }
        }
        return Arrays.copyOf(out, 2 * kept);
    }

    /** Deals one of {@code hands} whose cards are still free; falls back to the starting range. */
    private static void dealFrom(int[] hands, int[] deck, int deckSize, boolean[] taken, double range,
                                 Random random, int[] out, int at) {
        int count = hands.length / 2;
        for (int attempt = 0; attempt < 30; attempt++) {
            int k = random.nextInt(count);
            int a = hands[2 * k];
            int b = hands[2 * k + 1];
            if (!taken[a] && !taken[b]) {
                taken[a] = true;
                taken[b] = true;
                out[at] = a;
                out[at + 1] = b;
                return;
            }
        }
        dealInRange(deck, deckSize, taken, range, random, out, at);
    }

    private static int drawFree(int[] deck, int deckSize, boolean[] taken, Random random) {
        while (true) {
            int c = deck[random.nextInt(deckSize)];
            if (!taken[c]) {
                taken[c] = true;
                return c;
            }
        }
    }

    /**
     * Ranks the starting hands by the Chen formula, a well-known quick estimate of a hand's
     * preflop value, and turns each hand's place into a percentile.
     */
    private static double[][] startingPercentiles() {
        double[][] scores = new double[52][52];
        double[] all = new double[52 * 51 / 2];
        int n = 0;
        for (int a = 0; a < 52; a++) {
            for (int b = a + 1; b < 52; b++) {
                double score = chen(a, b);
                scores[a][b] = score;
                scores[b][a] = score;
                all[n++] = score;
            }
        }
        Arrays.sort(all);
        double[][] percentiles = new double[52][52];
        for (int a = 0; a < 52; a++) {
            for (int b = 0; b < 52; b++) {
                if (a != b) {
                    // The share of hands scoring lower, plus half of those scoring the same.
                    double score = scores[a][b];
                    int below = lowerBound(all, score);
                    int notAbove = upperBound(all, score);
                    percentiles[a][b] = (below + (notAbove - below) / 2.0) / all.length;
                }
            }
        }
        return percentiles;
    }

    private static double chen(int a, int b) {
        int high = Math.max(a >> 2, b >> 2);
        int low = Math.min(a >> 2, b >> 2);
        double score = switch (high) {
            case 12 -> 10;
            case 11 -> 8;
            case 10 -> 7;
            case 9 -> 6;
            default -> (high + 2) / 2.0;
        };
        if (high == low) {
            return Math.max(5, score * 2);
        }
        if ((a & 3) == (b & 3)) {
            score += 2;
        }
        int gap = high - low - 1;
        score -= switch (gap) {
            case 0 -> 0;
            case 1 -> 1;
            case 2 -> 2;
            case 3 -> 4;
            default -> 5;
        };
        if (gap <= 1 && high < 10) {
            score += 1;
        }
        return Math.ceil(score);
    }

    private static int lowerBound(double[] sorted, double value) {
        int lo = 0;
        int hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid] < value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static int upperBound(double[] sorted, double value) {
        int lo = 0;
        int hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid] <= value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }
}
