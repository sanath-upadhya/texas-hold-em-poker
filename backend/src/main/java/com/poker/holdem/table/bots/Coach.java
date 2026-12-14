package com.poker.holdem.table.bots;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.model.PlayerStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The practice coach: on the person's turn it works out their chance of winning against the hands
 * the bots likely hold (read from their betting the way the Hard bots read it), what a call needs,
 * and the move it suggests; after the move it says whether that was a good one.
 *
 * <p>The suggestion is the Hard bot's plan on its Rules numbers at a balanced style, without the
 * random parts (bluffs, traps), so the same spot always gets the same advice. Win chances come
 * from dealing the unknown cards many times ({@link Equity}), with a seed fixed per decision so
 * asking again gives the same number.
 *
 * <p>Not thread-safe: one coach per person at a table, called from the table's thread.
 */
public final class Coach {

    /** Deals per estimate: enough that the shown percentage moves by about 1 between runs. */
    static final int SAMPLES = 2500;
    /** Within this of what a call needs, folding and calling are both fine. */
    static final double CLOSE = 0.04;
    /** A mistake costing at least this share of the pot (and two big blinds) is costly. */
    static final double COSTLY_SHARE_OF_POT = 0.2;
    static final int COSTLY_BIG_BLINDS = 2;

    /** A move the coach suggests or the person made. {@code BET} is a raise when nobody has bet yet. */
    @Schema(name = "CoachMove", enumAsRef = true)
    public enum Move { FOLD, CHECK, CALL, BET, RAISE, ALL_IN }

    /** Why the coach suggests its move (the app words it). */
    @Schema(name = "CoachReason", enumAsRef = true)
    public enum Reason {
        /** Before the flop, nobody raised: strong enough to raise. */
        OPEN_RAISE,
        /** Before the flop, nobody raised: too weak to play, check for free. */
        FREE_CHECK,
        /** Before the flop, nobody raised: too weak to put chips in. */
        TOO_WEAK_TO_OPEN,
        /** Before the flop, facing a raise: strong enough to raise again. */
        RERAISE,
        /** The chance of winning is above what the call needs. */
        PRICE_IS_RIGHT,
        /** The chance of winning is below what the call needs. */
        PRICE_TOO_HIGH,
        /** After the flop, ahead of their likely hands: bet to be paid by worse. */
        VALUE_BET,
        /** After the flop, facing a bet and well ahead: raise. */
        VALUE_RAISE,
        /** After the flop, nobody bet and not strong enough to bet. */
        CHECK_BEHIND
    }

    /** What the person holds with the board, for the hint's one-line summary. */
    @Schema(name = "CoachMade", enumAsRef = true)
    public enum Made {
        /** Before the flop (see {@link Hint#startingTopPercent()}). */
        PREFLOP,
        NOTHING, WEAK_PAIR, SECOND_PAIR, TOP_PAIR, OVERPAIR, TWO_PAIR, TRIPS, STRAIGHT, FLUSH,
        FULL_HOUSE, QUADS, STRAIGHT_FLUSH,
        /** The best five are all on the board: everyone still in has at least this. */
        PLAYING_THE_BOARD
    }

    /** A draw to a better hand, with cards to come. */
    @Schema(name = "CoachDraw", enumAsRef = true)
    public enum Draw { NONE, GUTSHOT, OPEN_ENDED, FLUSH_DRAW, FLUSH_AND_STRAIGHT_DRAW }

    /** How the move went. */
    @Schema(name = "CoachVerdict", enumAsRef = true)
    public enum Verdict { GOOD, COULD_BE_BETTER, COSTLY }

    /** What one opponent likely holds: about the best {@code topPercent}% of hands. */
    public record Read(int seat, int topPercent) {}

    /**
     * Advice for one decision.
     *
     * @param equity the chance of winning (ties shared) against the opponents' likely hands, 0..1
     * @param needed the share of the pot after calling that the call costs (0 when nothing to call)
     * @param amount the "raise to" total for BET, RAISE and ALL_IN, the chips for CALL, else 0
     * @param startingTopPercent where the two hole cards rank among starting hands (top N%)
     * @param reads opponents whose betting narrowed what they likely hold
     */
    public record Hint(int handNumber, BettingRound street, double equity, double needed, Move move, long amount,
                       Reason reason, Made made, Draw draw, int startingTopPercent, int opponents,
                       long pot, long callAmount, List<Read> reads) {

        /** The chance of winning as a whole percentage. */
        public int winPercent() {
            return (int) Math.round(equity * 100);
        }

        public int neededPercent() {
            return (int) Math.round(needed * 100);
        }
    }

    /**
     * How the person's move compares with the hint.
     *
     * @param amount the "raise to" total of a BET, RAISE or ALL_IN, the chips added for CALL
     * @param cost about how many chips the move gave up on average compared with the suggestion
     *     (0 when it can't be told, e.g. a missed value bet)
     */
    public record Note(int handNumber, BettingRound street, Move played, long amount, Move suggested,
                       long suggestedAmount, Verdict verdict, long cost, double equity, double needed) {}

    private final RangeReader reader = new RangeReader();
    private final BotParams p = BotParams.hard();
    private final long bigBlind;

    public Coach(long bigBlind) {
        this.bigBlind = Math.max(1, bigBlind);
    }

    /**
     * Advice for the person in seat {@code legal.seat()}, from what they can see.
     *
     * @throws IllegalArgumentException if the view doesn't show their two hole cards
     */
    public Hint advise(TableView view, LegalActions legal) {
        TableView.SeatView me = view.seats().stream().filter(s -> s.seat() == legal.seat()).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Seat " + legal.seat() + " is not at the table"));
        if (me.holeCards().size() != 2) {
            throw new IllegalArgumentException("The coach needs the player's two hole cards");
        }
        List<TableView.SeatView> opponents = view.seats().stream()
                .filter(s -> s.seat() != me.seat())
                .filter(s -> s.status() == PlayerStatus.ACTIVE || s.status() == PlayerStatus.ALL_IN)
                .toList();
        boolean preflop = view.street() == BettingRound.PRE_FLOP || view.board().isEmpty();
        reader.remember(view, opponents, preflop);
        double[] ranges = reader.ranges(view, me, opponents, preflop);
        double[] boardRanges = reader.boardRanges(view, me, opponents, preflop);
        // The same spot gets the same number if asked again.
        Random random = new Random(31L * view.handNumber() + 7L * view.board().size() + view.potTotal());
        double equity = Equity.estimate(me.holeCards(), view.board(), ranges, boardRanges, SAMPLES, random);

        long pot = Math.max(view.potTotal(), 1);
        long call = legal.callAmount();
        double needed = call == 0 ? 0 : (double) call / (pot + call);
        int count = opponents.size();
        double fairShare = 1.0 / (count + 1);

        Plan plan = preflop
                ? preflop(view, legal, me, opponents, equity, needed, fairShare)
                : postflop(view, legal, equity, needed, fairShare);

        List<Read> reads = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double likely = (1 - ranges[i]) * (1 - boardRanges[i]);
            if (likely < 0.995) {
                reads.add(new Read(opponents.get(i).seat(), Math.max(1, (int) Math.round(likely * 100))));
            }
        }
        int top = (int) Math.max(1, Math.round(
                (1 - Equity.startingStrength(me.holeCards().get(0), me.holeCards().get(1))) * 100));
        return new Hint(view.handNumber(), view.street(), equity, needed, plan.move, plan.amount, plan.reason,
                made(me.holeCards(), view.board()), draw(me.holeCards(), view.board()), top, count,
                view.potTotal(), call, List.copyOf(reads));
    }

    private record Plan(Move move, long amount, Reason reason) {}

    private Plan preflop(TableView view, LegalActions legal, TableView.SeatView me,
                         List<TableView.SeatView> opponents, double equity, double needed, double fairShare) {
        double relative = equity / fairShare;
        double positionBonus = (SmartBotPolicy.position(view, me, opponents) - 0.5) * 0.3;
        int count = opponents.size();
        if (!SmartBotPolicy.preflopRaised(view, legal)) {
            double openAt = p.get(BotParam.OPEN_AT) + p.get(BotParam.OPEN_PER_OPPONENT) * (count - 1) - positionBonus;
            if (relative >= openAt && legal.canRaise()) {
                long open = Math.round(view.currentBet() * p.get(BotParam.OPEN_SIZE));
                return raise(legal, false, open + SmartBotPolicy.limpers(view, legal), Reason.OPEN_RAISE);
            }
            if (legal.canCheck()) {
                return new Plan(Move.CHECK, 0, Reason.FREE_CHECK);
            }
            return new Plan(Move.FOLD, 0, Reason.TOO_WEAK_TO_OPEN);
        }
        double reraiseAt = p.get(BotParam.RERAISE_AT) + p.get(BotParam.RERAISE_PER_OPPONENT) * (count - 1)
                - positionBonus;
        if (relative >= reraiseAt && legal.canRaise() && (count <= 2 || relative >= reraiseAt + 0.3)) {
            return raise(legal, false, view.currentBet() * 3, Reason.RERAISE);
        }
        if (legal.canCheck()) {
            return new Plan(Move.CHECK, 0, Reason.FREE_CHECK);
        }
        // Calling deep also buys the chance to win more later, so it can be a little under the price.
        double deep = legal.callAmount() * 10 < me.stack() ? 0.85 : 1.0;
        boolean calls = equity >= needed * deep + p.get(BotParam.PREFLOP_CALL_MARGIN)
                && relative >= p.get(BotParam.PREFLOP_CALL_FLOOR);
        return calls ? call(legal, me, Reason.PRICE_IS_RIGHT) : new Plan(Move.FOLD, 0, Reason.PRICE_TOO_HIGH);
    }

    private Plan postflop(TableView view, LegalActions legal, double equity, double needed, double fairShare) {
        long pot = Math.max(view.potTotal(), 1);
        double strongAt = above(fairShare, p.get(BotParam.VALUE_BET_AT));
        double monsterAt = above(fairShare, p.get(BotParam.MONSTER_AT));
        if (legal.canCheck()) {
            if (equity >= strongAt && legal.canRaise()) {
                BotParam size = equity >= monsterAt ? BotParam.BET_SIZE_BIG : BotParam.BET_SIZE_VALUE;
                long bet = Math.max(1, Math.round(pot * p.get(size)));
                return raise(legal, view.currentBet() == 0, view.currentBet() + bet, Reason.VALUE_BET);
            }
            return new Plan(Move.CHECK, 0, Reason.CHECK_BEHIND);
        }
        double raiseAt = above(fairShare, p.get(BotParam.RAISE_AT));
        if (equity >= raiseAt && legal.canRaise()) {
            return raise(legal, false, view.currentBet() * 2 + view.potTotal() / 2, Reason.VALUE_RAISE);
        }
        TableView.SeatView me = view.seats().stream().filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow();
        return equity >= needed - p.get(BotParam.CALL_MARGIN)
                ? call(legal, me, Reason.PRICE_IS_RIGHT)
                : new Plan(Move.FOLD, 0, Reason.PRICE_TOO_HIGH);
    }

    /** {@code nothingBet}: no bet yet this street, so the raise is a bet. */
    private static Plan raise(LegalActions legal, boolean nothingBet, long target, Reason reason) {
        if (!legal.canRaise()) {
            return legal.canCheck() ? new Plan(Move.CHECK, 0, reason) : new Plan(Move.CALL, legal.callAmount(), reason);
        }
        long to = Math.max(legal.minRaiseTo(), Math.min(target, legal.maxRaiseTo()));
        if (to >= legal.maxRaiseTo()) {
            return new Plan(Move.ALL_IN, legal.maxRaiseTo(), reason);
        }
        return new Plan(nothingBet ? Move.BET : Move.RAISE, to, reason);
    }

    private static Plan call(LegalActions legal, TableView.SeatView me, Reason reason) {
        return new Plan(Move.CALL, Math.min(legal.callAmount(), me.stack()), reason);
    }

    /**
     * How the person's move compares with {@code hint}.
     *
     * @param type the move as the table recorded it
     * @param added the chips it put in
     * @param streetBet their total bet this street after it (the "raise to" of a bet or raise)
     */
    public Note grade(Hint hint, ActionType type, long added, long streetBet) {
        Move played = switch (type) {
            case FOLD -> Move.FOLD;
            case CHECK -> Move.CHECK;
            case CALL -> Move.CALL;
            case BET -> Move.BET;
            case RAISE -> Move.RAISE;
            case ALL_IN -> added <= hint.callAmount() ? Move.CALL : Move.ALL_IN;
        };
        long amount = played == Move.CALL ? added : played == Move.FOLD || played == Move.CHECK ? 0 : streetBet;
        double eq = hint.equity();
        long pot = hint.pot();
        long call = hint.callAmount();
        // What calling is worth on average if the hand went to showdown now (folding is worth 0).
        double callValue = eq * (pot + call) - call;
        double costlyAt = Math.max(COSTLY_BIG_BLINDS * bigBlind, COSTLY_SHARE_OF_POT * pot);

        Verdict verdict;
        long cost = 0;
        Move suggested = hint.move();
        if (group(played) == group(suggested)) {
            verdict = Verdict.GOOD;
            if (group(played) == 2 && eq < 0.7 && hint.amount() > 0 && amount > hint.amount() * 2.5) {
                verdict = Verdict.COULD_BE_BETTER; // far bigger than the hand needs
            }
        } else if (played == Move.FOLD && call == 0) {
            cost = Math.round(eq * pot); // folded when checking was free
            verdict = cost >= costlyAt ? Verdict.COSTLY : Verdict.COULD_BE_BETTER;
        } else if (call > 0 && (played == Move.FOLD || played == Move.CALL)
                && (suggested == Move.FOLD || suggested == Move.CALL)
                && Math.abs(eq - hint.needed()) < CLOSE) {
            verdict = Verdict.GOOD; // a close call either way
        } else if (played == Move.FOLD) {
            cost = Math.round(Math.max(0, callValue));
            verdict = cost >= costlyAt ? Verdict.COSTLY : Verdict.COULD_BE_BETTER;
        } else if (played == Move.CALL && suggested == Move.FOLD) {
            cost = Math.round(Math.max(0, -callValue));
            verdict = cost >= costlyAt ? Verdict.COSTLY : Verdict.COULD_BE_BETTER;
        } else if (group(played) == 2 && group(suggested) < 2) {
            // Bet or raised a hand the coach would check or fold: worth it only if they fold. If called:
            long theyAdd = Math.max(0, added - call); // what a bettor adds to call it
            double calledValue = eq * (pot + added + theyAdd) - added;
            cost = Math.round(Math.max(0, -calledValue));
            boolean hopeless = eq < Math.max(0.2, hint.needed() - 0.1);
            verdict = cost >= costlyAt && hopeless ? Verdict.COSTLY : Verdict.COULD_BE_BETTER;
        } else {
            verdict = Verdict.COULD_BE_BETTER; // checked or called where a bet would win more
        }
        return new Note(hint.handNumber(), hint.street(), played, amount, suggested, hint.amount(), verdict, cost,
                eq, hint.needed());
    }

    /** 0 fold, 1 check or call, 2 bet, raise or all in. */
    private static int group(Move m) {
        return switch (m) {
            case FOLD -> 0;
            case CHECK, CALL -> 1;
            case BET, RAISE, ALL_IN -> 2;
        };
    }

    /** What the hole cards make with the board, in the terms players use. */
    static Made made(List<Card> hole, List<Card> board) {
        if (board.size() < 3) {
            return Made.PREFLOP;
        }
        List<Card> all = new ArrayList<>(hole);
        all.addAll(board);
        HandRank rank = HandEvaluator.evaluate(all).rank();
        if (board.size() == 5 && HandEvaluator.evaluate(board).compareTo(HandEvaluator.evaluate(all)) == 0) {
            return Made.PLAYING_THE_BOARD;
        }
        return switch (rank) {
            case ROYAL_FLUSH, STRAIGHT_FLUSH -> Made.STRAIGHT_FLUSH;
            case FOUR_OF_A_KIND -> Made.QUADS;
            case FULL_HOUSE -> Made.FULL_HOUSE;
            case FLUSH -> Made.FLUSH;
            case STRAIGHT -> Made.STRAIGHT;
            case THREE_OF_A_KIND -> Made.TRIPS;
            case TWO_PAIR -> pairsFromHole(hole, board) >= 1 ? Made.TWO_PAIR : pair(hole, board);
            case ONE_PAIR -> pair(hole, board);
            case HIGH_CARD -> Made.NOTHING;
        };
    }

    /** How many of the hand's pairs use a hole card. */
    private static int pairsFromHole(List<Card> hole, List<Card> board) {
        int n = 0;
        if (hole.get(0).rank() == hole.get(1).rank()) {
            return 1;
        }
        for (Card h : hole) {
            if (board.stream().anyMatch(b -> b.rank() == h.rank())) {
                n++;
            }
        }
        return n;
    }

    private static Made pair(List<Card> hole, List<Card> board) {
        int[] boardRanks = board.stream().mapToInt(c -> c.rank().value()).distinct().sorted().toArray();
        int top = boardRanks[boardRanks.length - 1];
        int second = boardRanks.length > 1 ? boardRanks[boardRanks.length - 2] : -1;
        int a = hole.get(0).rank().value();
        int b = hole.get(1).rank().value();
        if (a == b) {
            if (a > top) {
                return Made.OVERPAIR;
            }
            return a > second ? Made.SECOND_PAIR : Made.WEAK_PAIR;
        }
        int paired = -1;
        for (int r : new int[] {a, b}) {
            for (int br : boardRanks) {
                if (br == r) {
                    paired = Math.max(paired, r);
                }
            }
        }
        if (paired < 0) {
            return Made.NOTHING; // the pair is on the board
        }
        if (paired == top) {
            return Made.TOP_PAIR;
        }
        return paired == second ? Made.SECOND_PAIR : Made.WEAK_PAIR;
    }

    /** A draw that uses a hole card, while cards are still to come and the hand isn't made yet. */
    static Draw draw(List<Card> hole, List<Card> board) {
        if (board.size() < 3 || board.size() >= 5) {
            return Draw.NONE;
        }
        List<Card> all = new ArrayList<>(hole);
        all.addAll(board);
        HandRank rank = HandEvaluator.evaluate(all).rank();
        boolean flushDraw = false;
        if (rank.compareTo(HandRank.FLUSH) < 0) {
            for (Card h : hole) {
                long suited = all.stream().filter(c -> c.suit() == h.suit()).count();
                if (suited == 4) {
                    flushDraw = true;
                }
            }
        }
        int outs = 0;
        if (rank.compareTo(HandRank.STRAIGHT) < 0) {
            int mask = rankMask(all);
            int boardMask = rankMask(board);
            for (int r = 2; r <= 14; r++) {
                int with = mask | bit(r);
                if ((mask & bit(r)) == 0 && hasStraight(with) && !hasStraight(boardMask | bit(r))) {
                    outs++;
                }
            }
        }
        if (flushDraw && outs > 0) {
            return Draw.FLUSH_AND_STRAIGHT_DRAW;
        }
        if (flushDraw) {
            return Draw.FLUSH_DRAW;
        }
        return outs >= 2 ? Draw.OPEN_ENDED : outs == 1 ? Draw.GUTSHOT : Draw.NONE;
    }

    private static int bit(int rank) {
        return 1 << rank;
    }

    private static int rankMask(List<Card> cards) {
        int mask = 0;
        for (Card c : cards) {
            mask |= bit(c.rank().value());
        }
        return mask;
    }

    private static boolean hasStraight(int mask) {
        if ((mask & bit(14)) != 0) {
            mask |= bit(1); // the ace also plays low
        }
        for (int low = 1; low <= 10; low++) {
            int run = 0b11111 << low;
            if ((mask & run) == run) {
                return true;
            }
        }
        return false;
    }

    private static double above(double fairShare, double share) {
        return fairShare + share * (1 - fairShare);
    }
}
