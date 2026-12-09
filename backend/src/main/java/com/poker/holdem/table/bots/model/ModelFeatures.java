package com.poker.holdem.table.bots.model;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.engine.TableView.SeatView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.EvaluatedHand;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.model.PlayerStatus;
import com.poker.holdem.table.BotPolicy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the bots' trained model sees and what it can do: a line-by-line copy of
 * {@code training/holdem/features.py}. {@code ModelFeaturesParityTest} checks the two give the
 * same numbers on {@code training/fixtures/features.jsonl}; change both together and bump
 * {@link #VERSION}.
 */
public final class ModelFeatures {

    public static final int VERSION = 2;
    public static final int COUNT = 54;

    public static final int FOLD = 0;
    public static final int CHECK_CALL = 1;
    public static final int RAISE_MIN = 2;
    public static final int RAISE_HALF_POT = 3;
    public static final int RAISE_POT = 4;
    public static final int RAISE_TWO_POTS = 5;
    public static final int ALL_IN = 6;
    public static final int ACTIONS = 7;

    private static final BettingRound[] STREETS = {
        BettingRound.PRE_FLOP, BettingRound.FLOP, BettingRound.TURN, BettingRound.RIVER
    };
    private static final int HAND_RANKS = HandRank.values().length;

    private ModelFeatures() {}

    /** The features of the decision {@code view}'s viewer faces, in the Python order. */
    public static double[] of(TableView view, LegalActions legal) {
        int mySeat = legal.seat();
        SeatView me = seat(view, mySeat);
        List<Card> hole = me.holeCards();
        List<Card> board = view.board();
        double[] f = new double[COUNT];
        int i = 0;

        int a = hole.get(0).rank().ordinal();
        int b = hole.get(1).rank().ordinal();
        int hi = Math.max(a, b);
        int lo = Math.min(a, b);
        f[i++] = hi / 12.0;
        f[i++] = lo / 12.0;
        f[i++] = hi == lo ? 1 : 0;
        f[i++] = hole.get(0).suit() == hole.get(1).suit() ? 1 : 0;
        f[i++] = (hi - lo) / 12.0;

        for (double v : madeHand(hole, board)) {
            f[i++] = v;
        }
        for (double v : board(board)) {
            f[i++] = v;
        }
        for (BettingRound s : STREETS) {
            f[i++] = view.street() == s ? 1 : 0;
        }

        long pot = Math.max(view.potTotal(), 1);
        long call = legal.callAmount();
        long deepestOther = 0;
        for (SeatView s : view.seats()) {
            if (s.seat() != mySeat && s.status() == PlayerStatus.ACTIVE) {
                deepestOther = Math.max(deepestOther, s.stack());
            }
        }
        f[i++] = call > 0 ? (double) call / (pot + call) : 0;
        f[i++] = me.stack() > 0 ? Math.min((double) call / me.stack(), 1.0) : 1.0;
        f[i++] = cap((double) Math.min(me.stack(), deepestOther) / pot, 20);
        f[i++] = cap((double) view.currentBet() / pot, 4);
        f[i++] = cap((double) me.streetBet() / pot, 4);
        f[i++] = legal.canRaise() ? cap((double) (legal.minRaiseTo() - me.streetBet()) / pot, 4) : 0;
        f[i++] = legal.canCheck() ? 1 : 0;
        f[i++] = legal.canRaise() ? 1 : 0;
        f[i++] = (double) me.stack() / (me.stack() + pot);

        int others = 0;
        int inHand = 0;
        int allIn = 0;
        int betThisStreet = 0;
        for (SeatView s : view.seats()) {
            if (s.seat() == mySeat || s.status() == null) {
                continue;
            }
            others++;
            if (s.status() != PlayerStatus.FOLDED) {
                inHand++;
                if (s.streetBet() > 0) {
                    betThisStreet++;
                }
            }
            if (s.status() == PlayerStatus.ALL_IN) {
                allIn++;
            }
        }
        f[i++] = inHand / 9.0;
        f[i++] = others / 9.0;
        f[i++] = allIn / 9.0;
        f[i++] = actingAfter(view, mySeat) / 9.0;
        f[i++] = mySeat == view.buttonSeat() ? 1 : 0;
        f[i++] = betThisStreet / 9.0;
        for (double v : history(view, mySeat, pot)) {
            f[i++] = v;
        }
        if (i != COUNT) {
            throw new IllegalStateException("Built " + i + " features, expected " + COUNT);
        }
        return f;
    }

    /** Which actions are allowed: fold only when there's something to call, raises only when legal. */
    public static boolean[] legalMask(LegalActions legal) {
        boolean[] m = new boolean[ACTIONS];
        m[FOLD] = !legal.canCheck();
        m[CHECK_CALL] = true;
        for (int k = RAISE_MIN; k <= ALL_IN; k++) {
            m[k] = legal.canRaise();
        }
        return m;
    }

    /** The "raise to" total of a raise action. */
    public static long raiseTo(TableView view, LegalActions legal, int action) {
        if (action == RAISE_MIN) {
            return legal.minRaiseTo();
        }
        if (action == ALL_IN) {
            return legal.maxRaiseTo();
        }
        long num = action == RAISE_TWO_POTS ? 2 : 1;
        long den = action == RAISE_HALF_POT ? 2 : 1;
        long target = view.currentBet() + (view.potTotal() + legal.callAmount()) * num / den;
        return Math.max(legal.minRaiseTo(), Math.min(target, legal.maxRaiseTo()));
    }

    /** The move for an action. */
    public static BotPolicy.Move move(TableView view, LegalActions legal, int action) {
        return switch (action) {
            case FOLD -> new BotPolicy.Move(ActionType.FOLD, 0);
            case CHECK_CALL -> new BotPolicy.Move(legal.canCheck() ? ActionType.CHECK : ActionType.CALL, 0);
            default -> new BotPolicy.Move(view.currentBet() == 0 ? ActionType.BET : ActionType.RAISE,
                    raiseTo(view, legal, action));
        };
    }

    /** How the hand has gone (version 2); earlier streets only count once they're over. */
    private static double[] history(TableView view, int mySeat, long pot) {
        List<TableView.StreetHistory> h = view.history();
        double[] out = new double[12];
        if (h.isEmpty()) {
            return out;
        }
        int current = h.size() - 1;
        Set<Integer> inHand = new HashSet<>();
        for (SeatView s : view.seats()) {
            if (s.status() == PlayerStatus.ACTIVE || s.status() == PlayerStatus.ALL_IN) {
                inHand.add(s.seat());
            }
        }
        int last = -1;
        for (int k = current; k >= 0 && last < 0; k--) {
            last = h.get(k).lastAggressor();
        }
        int preflopRaiser = h.get(0).lastAggressor();
        out[0] = Math.min(h.get(0).raises(), 4) / 4.0;
        out[1] = preflopRaiser == mySeat ? 1 : 0;
        out[2] = preflopRaiser >= 0 && preflopRaiser != mySeat && inHand.contains(preflopRaiser) ? 1 : 0;
        out[3] = current > 1 && h.get(1).raises() > 0 ? 1 : 0;
        out[4] = current > 1 && h.get(1).lastAggressor() == mySeat ? 1 : 0;
        out[5] = current > 2 && h.get(2).raises() > 0 ? 1 : 0;
        out[6] = current > 2 && h.get(2).lastAggressor() == mySeat ? 1 : 0;
        out[7] = Math.min(h.get(current).raises(), 4) / 4.0;
        out[8] = (double) h.get(0).chipsIn() / pot;
        out[9] = current >= 1 ? (double) h.get(1).chipsIn() / pot : 0;
        out[10] = last >= 0 && last != mySeat && inHand.contains(last)
                && order(last, view.buttonSeat()) > order(mySeat, view.buttonSeat()) ? 1 : 0;
        out[11] = last == mySeat ? 1 : 0;
        return out;
    }

    private static SeatView seat(TableView view, int seat) {
        return view.seats().stream().filter(s -> s.seat() == seat).findFirst().orElseThrow();
    }

    private static double cap(double x, double top) {
        return Math.min(x, top) / top;
    }

    private static int actingAfter(TableView view, int mySeat) {
        int mine = order(mySeat, view.buttonSeat());
        int n = 0;
        for (SeatView s : view.seats()) {
            if (s.seat() != mySeat && s.status() == PlayerStatus.ACTIVE && order(s.seat(), view.buttonSeat()) > mine) {
                n++;
            }
        }
        return n;
    }

    private static int order(int seat, int button) {
        return Math.floorMod(seat - button - 1, 10);
    }

    private static double[] madeHand(List<Card> hole, List<Card> board) {
        double[] out = new double[HAND_RANKS + 4];
        if (board.size() < 3) {
            return out;
        }
        List<Card> all = new ArrayList<>(hole);
        all.addAll(board);
        EvaluatedHand best = HandEvaluator.evaluate(all);
        out[best.rank().ordinal()] = 1;
        int i = HAND_RANKS;
        out[i] = best.bestFive().stream().filter(hole::contains).count() / 2.0;
        if (best.rank() == HandRank.ONE_PAIR) {
            out[i + 1] = pairLevel(best.tiebreakers().get(0).ordinal(), hole, board);
        }
        if (board.size() < 5) {
            out[i + 2] = flushDraw(hole, board) && best.rank().compareTo(HandRank.FLUSH) < 0 ? 1 : 0;
            if (best.rank().compareTo(HandRank.STRAIGHT) < 0) {
                out[i + 3] = Math.min(straightOuts(hole, board), 2) / 2.0;
            }
        }
        return out;
    }

    private static double pairLevel(int pairRank, List<Card> hole, List<Card> board) {
        int h0 = hole.get(0).rank().ordinal();
        int h1 = hole.get(1).rank().ordinal();
        TreeSet<Integer> boardRanks = new TreeSet<>();
        board.forEach(c -> boardRanks.add(c.rank().ordinal()));
        List<Integer> desc = new ArrayList<>(boardRanks.descendingSet());
        if (pairRank != h0 && pairRank != h1) {
            return 0;
        }
        if (h0 == h1) {
            return pairRank > desc.get(0) ? 1 : 0.25;
        }
        int place = desc.indexOf(pairRank);
        return place == 0 ? 0.75 : place == 1 ? 0.5 : 0.25;
    }

    private static boolean flushDraw(List<Card> hole, List<Card> board) {
        for (int suit = 0; suit < 4; suit++) {
            int s = suit;
            if (hole.stream().noneMatch(c -> c.suit().ordinal() == s)) {
                continue;
            }
            long n = hole.stream().filter(c -> c.suit().ordinal() == s).count()
                    + board.stream().filter(c -> c.suit().ordinal() == s).count();
            if (n == 4) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasStraight(Set<Integer> ranks) {
        Set<Integer> bits = new HashSet<>(ranks);
        if (bits.contains(12)) {
            bits.add(-1);
        }
        for (int r = -1; r < 9; r++) {
            boolean run = true;
            for (int k = 0; k < 5 && run; k++) {
                run = bits.contains(r + k);
            }
            if (run) {
                return true;
            }
        }
        return false;
    }

    private static int straightOuts(List<Card> hole, List<Card> board) {
        Set<Integer> ranks = new HashSet<>();
        Set<Integer> boardRanks = new HashSet<>();
        hole.forEach(c -> ranks.add(c.rank().ordinal()));
        board.forEach(c -> {
            ranks.add(c.rank().ordinal());
            boardRanks.add(c.rank().ordinal());
        });
        int outs = 0;
        for (int r = 0; r < 13; r++) {
            if (ranks.contains(r)) {
                continue;
            }
            Set<Integer> with = new HashSet<>(ranks);
            with.add(r);
            Set<Integer> boardWith = new HashSet<>(boardRanks);
            boardWith.add(r);
            if (hasStraight(with) && !hasStraight(boardWith)) {
                outs++;
            }
        }
        return outs;
    }

    private static double[] board(List<Card> board) {
        if (board.isEmpty()) {
            return new double[4];
        }
        Set<Integer> distinct = new HashSet<>();
        int high = 0;
        int[] suits = new int[4];
        for (Card c : board) {
            distinct.add(c.rank().ordinal());
            high = Math.max(high, c.rank().ordinal());
            suits[c.suit().ordinal()]++;
        }
        boolean paired = distinct.size() < board.size();
        int mostSuit = 0;
        for (int s : suits) {
            mostSuit = Math.max(mostSuit, s);
        }
        if (distinct.contains(12)) {
            distinct.add(-1);
        }
        int connected = 0;
        for (int r = -1; r < 9; r++) {
            int n = 0;
            for (int k = 0; k < 5; k++) {
                if (distinct.contains(r + k)) {
                    n++;
                }
            }
            connected = Math.max(connected, n);
        }
        return new double[] {paired ? 1 : 0, mostSuit / 5.0, connected / 5.0, high / 12.0};
    }
}
