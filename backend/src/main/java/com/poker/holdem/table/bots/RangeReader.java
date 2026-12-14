package com.poker.holdem.table.bots;

import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.PlayerStatus;
import java.util.Arrays;
import java.util.List;

/**
 * Reads opponents' likely hands from how they bet, as the Hard bots do (and the practice coach,
 * for the person's opponents): which share of the weakest starting hands, and after the flop of
 * the hands weakest on the board, each opponent is unlikely to hold. It remembers what it saw at
 * each decision for the rest of the hand, because a view only shows the current street's bets.
 *
 * <p>Not thread-safe: one reader per player it reads for.
 */
final class RangeReader {

    static final int MAX_SEATS = 10;

    /** Flop, turn, river: the share of hands weakest on the board a bettor rarely holds. */
    private static final double[] BETTOR_ON_BOARD = {0.35, 0.45, 0.55};
    /** The same for an opponent who is still in without having bet this street. */
    private static final double[] STAYED_ON_BOARD = {0.0, 0.15, 0.2};
    /**
     * How much more a raise over this bot's own bet says than a bet: raisers rarely hold a hand
     * that only beats a bettor's.
     */
    private static final double RAISED_ME_ON_BOARD = 0.35;
    /** The same before the flop: a re-raise over this bot's own raise. */
    private static final double RERAISED_ME = 0.15;
    /**
     * How much of what an opponent's betting before the flop said still holds after it (the
     * board has changed which hands are strong, so not all of it).
     */
    private static final double PREFLOP_CARRY = 0.7;
    /** How much of what a bet on an earlier street said still holds on later ones. */
    private static final double EARLIER_BET_CARRY = 0.5;
    /** A bet of this share of the pot (or more) says all a bet can; smaller ones say less. */
    private static final double FULL_BET = 0.75;
    /** The least a bet after the flop says, however small. */
    private static final double SMALLEST_BET_WEIGHT = 0.2;
    /** The least a raise before the flop says (a min-raise says a little more than this). */
    private static final double SMALLEST_RAISE_WEIGHT = 0.3;

    /**
     * What Hard remembers of the hand so far, kept because the table only shows this street's
     * bets: the hand it belongs to, its big blind, and by seat how much of the weakest starting
     * hands each opponent's betting before the flop rules out and the board-range share an
     * opponent's bet on an earlier street earned.
     */
    private int readHand = Integer.MIN_VALUE;
    private long bigBlind = 1;
    private final double[] preflopRead = new double[MAX_SEATS];
    private final double[] earlierBet = new double[MAX_SEATS];


    /**
     * Keeps, for the rest of the hand, what each opponent's betting has said: before the flop,
     * raising or calling a raise (more for a bigger raise); after it, betting or raising a street.
     * Hard sees the table only when it acts, so it learns this from the bets it sees then.
     */
    void remember(TableView view, List<TableView.SeatView> opponents, boolean preflop) {
        if (view.handNumber() != readHand) {
            readHand = view.handNumber();
            bigBlind = Math.max(1, smallestBlind(view));
            Arrays.fill(preflopRead, 0);
            Arrays.fill(earlierBet, 0);
        }
        for (TableView.SeatView o : opponents) {
            if (o.seat() >= MAX_SEATS) {
                continue;
            }
            boolean aggressor = o.streetBet() > 0 && o.streetBet() == view.currentBet();
            if (preflop) {
                if (o.streetBet() > bigBlind) {
                    double read = (aggressor ? 0.55 : 0.4) * sizeWeight(view, o, true);
                    preflopRead[o.seat()] = Math.max(preflopRead[o.seat()], read);
                }
            } else if (aggressor) {
                double read = BETTOR_ON_BOARD[view.board().size() - 3] * sizeWeight(view, o, false);
                earlierBet[o.seat()] = Math.max(earlierBet[o.seat()], read * EARLIER_BET_CARRY);
            }
        }
    }

    /**
     * How much a bet says about the bettor's hand, by its size: a bet of {@link #FULL_BET} of the
     * pot or more (before the flop a raise to three big blinds) says all a bet can; a small one,
     * cheap to make with anything, much less. Without this Hard folded too often to small bets.
     */
    private double sizeWeight(TableView view, TableView.SeatView o, boolean preflop) {
        long bet = o.streetBet();
        if (preflop) {
            double bigBlinds = bet / (double) bigBlind; // 2 = a min-raise, 3 = three big blinds
            return Math.max(SMALLEST_RAISE_WEIGHT, Math.min(1, (bigBlinds - 1) / 2));
        }
        double shareOfPot = bet / (double) Math.max(1, view.potTotal() - bet);
        return Math.max(SMALLEST_BET_WEIGHT, Math.min(1, shareOfPot / FULL_BET));
    }

    /** Whether this bot has bet or raised this street and been raised. */
    private static boolean raisedMe(TableView view, TableView.SeatView me) {
        return me.streetBet() > 0 && me.streetBet() < view.currentBet();
    }

    /**
     * The fraction of the weakest starting hands each opponent is unlikely to hold. Players still in after the flop rarely hold the worst hands, nor do those who
     * raised or called a raise before it, and someone who bet or raised this street holds a
     * stronger range again, more so the bigger the bet.
     */
    double[] ranges(TableView view, TableView.SeatView me, List<TableView.SeatView> opponents,
                            boolean preflop) {
        double[] ranges = new double[opponents.size()];
        for (int i = 0; i < ranges.length; i++) {
            TableView.SeatView o = opponents.get(i);
            boolean aggressor = o.streetBet() > 0 && o.streetBet() == view.currentBet();
            double range = preflop ? 0 : 0.15;
            if (!preflop && o.seat() < MAX_SEATS) {
                range = Math.max(range, preflopRead[o.seat()] * PREFLOP_CARRY);
            }
            if (aggressor && (!preflop || o.streetBet() > bigBlind)) {
                range += (preflop ? 0.55 : 0.35) * sizeWeight(view, o, preflop);
                if (preflop && me.streetBet() > bigBlind && raisedMe(view, me)) {
                    range += RERAISED_ME;
                }
            }
            if (o.status() == PlayerStatus.ALL_IN) {
                range += 0.1;
            }
            ranges[i] = Math.min(range, 0.85);
        }
        return ranges;
    }

    /**
     * After the flop, the fraction of hands weakest on the board as it is now that each opponent
     * is unlikely to hold. Someone who bets into it usually has something
     * on this board, more so on later streets and with bigger bets, someone who raises its own
     * bet more so again, and someone who stayed in has something too, more if they bet an
     * earlier street. Without it Hard called small bets down with hands that were well ahead of
     * a random hand but behind a betting one.
     */
    double[] boardRanges(TableView view, TableView.SeatView me, List<TableView.SeatView> opponents,
                                 boolean preflop) {
        double[] ranges = new double[opponents.size()];
        if (preflop) {
            return ranges;
        }
        int street = view.board().size() - 3; // 0 flop, 1 turn, 2 river
        for (int i = 0; i < ranges.length; i++) {
            TableView.SeatView o = opponents.get(i);
            boolean aggressor = o.streetBet() > 0 && o.streetBet() == view.currentBet();
            double stayed = STAYED_ON_BOARD[street];
            if (o.seat() < MAX_SEATS) {
                stayed = Math.max(stayed, earlierBet[o.seat()]);
            }
            double bettor = raisedMe(view, me)
                    ? BETTOR_ON_BOARD[street] + RAISED_ME_ON_BOARD
                    : BETTOR_ON_BOARD[street] * sizeWeight(view, o, false);
            ranges[i] = aggressor ? Math.max(stayed, bettor) : stayed;
        }
        return ranges;
    }

    static long smallestBlind(TableView view) {
        return view.seats().stream().mapToLong(TableView.SeatView::streetBet).filter(b -> b > 0).min().orElse(0)
                * 2;
    }

}
