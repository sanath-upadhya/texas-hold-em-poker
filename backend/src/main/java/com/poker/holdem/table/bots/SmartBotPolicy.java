package com.poker.holdem.table.bots;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.PlayerStatus;
import com.poker.holdem.table.BotPolicy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

/**
 * The Medium and Hard practice bots. Both work out their equity (their share of the pot at a
 * showdown) by dealing out the unknown cards many times, then weigh it against the price of a call
 * and bet for value when they're ahead. What sets them apart is the {@link Skill}: Hard reads its
 * opponents' likely hands from how they bet, plays its position, keeps the lead after raising
 * before the flop, sets traps and varies its bet sizes; Medium misjudges its odds more often and
 * does none of that.
 *
 * <p>The style runs from 0 (cautious) to 100 (aggressive); 50 is balanced. Aggressive bots bet,
 * raise and bluff more and call more loosely; cautious ones need a stronger hand to put chips in.
 *
 * <p>Not thread-safe: each instance belongs to one bot, and the table calls it from one thread.
 */
public final class SmartBotPolicy implements BotPolicy, ParameterizedBot {

    public static final int BALANCED = 50;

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
     * How well a bot plays. {@code samples} is how many deals each equity estimate uses;
     * {@code noise} is how far off the bot's sense of its equity can be. The rest say which of
     * Hard's habits it has. Its numbers (thresholds, rates, sizes) are {@link BotParams}.
     */
    public record Skill(String name, int samples, double noise, boolean readsRanges,
                        boolean playsPosition, boolean keepsInitiative, boolean setsTraps) {

        public static final Skill MEDIUM = new Skill("Medium", 250, 0.08, false, false, false, false);
        public static final Skill HARD = new Skill("Hard", 800, 0.0, true, true, true, true);

        /** This skill's Rules numbers. */
        public BotParams rules() {
            return readsRanges ? BotParams.hard() : BotParams.medium();
        }
    }

    private final Skill skill;
    private final int style;
    private final PerHand params;
    /** This hand's numbers, set at the start of each decision. */
    private BotParams p;
    /** The hand in which this bot made the last raise before the flop, or -1. */
    private int preflopAggressorInHand = -1;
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

    private static final int MAX_SEATS = 10;

    public SmartBotPolicy(Skill skill, int style) {
        this(skill, style, skill::rules);
    }

    /** A bot that plays each hand with the numbers {@code params} gives at its start. */
    public SmartBotPolicy(Skill skill, int style, Supplier<BotParams> params) {
        if (style < 0 || style > 100) {
            throw new IllegalArgumentException("style must be between 0 and 100");
        }
        this.skill = skill;
        this.style = style;
        this.params = new PerHand(params);
        this.p = this.params.current();
    }

    @Override
    public BotParams params() {
        return params.current();
    }

    public Skill skill() {
        return skill;
    }

    public int style() {
        return style;
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        TableView.SeatView me = view.seats().stream()
                .filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow();
        p = params.forHand(view.handNumber());
        List<TableView.SeatView> opponents = view.seats().stream()
                .filter(s -> s.seat() != me.seat())
                .filter(s -> s.status() == PlayerStatus.ACTIVE || s.status() == PlayerStatus.ALL_IN)
                .toList();
        boolean preflop = view.street() == BettingRound.PRE_FLOP || view.board().isEmpty();
        if (skill.readsRanges()) {
            remember(view, opponents, preflop);
        }
        // -1 (most cautious) .. 0 (balanced) .. +1 (most aggressive)
        double lean = (style - BALANCED) / 50.0;

        double equity = Equity.estimate(me.holeCards(), view.board(), ranges(view, me, opponents, preflop),
                boardRanges(view, me, opponents, preflop), skill.samples(), random);
        if (skill.noise() > 0) {
            equity = clamp(equity + random.nextGaussian() * skill.noise());
        }
        int count = opponents.size();
        double fairShare = 1.0 / (count + 1);
        double position = skill.playsPosition() ? position(view, me, opponents) : 0.5;
        Decision d = new Decision(view, legal, me, random, lean, equity, count, fairShare, position);

        Move move = preflop ? preflop(d) : postflop(d);
        if (preflop && (move.type() == ActionType.RAISE || move.type() == ActionType.ALL_IN)) {
            preflopAggressorInHand = view.handNumber();
        }
        return move;
    }

    private record Decision(TableView view, LegalActions legal, TableView.SeatView me, Random random,
                            double lean, double equity, int opponents, double fairShare, double position) {

        long pot() {
            return Math.max(view.potTotal(), 1);
        }

        /** The share of the pot (after calling) that a call costs: the equity a call needs. */
        double priceOfCall() {
            long call = legal.callAmount();
            return call == 0 ? 0 : (double) call / (pot() + call);
        }

        boolean chance(double probability) {
            return random.nextDouble() < probability;
        }
    }

    private Move preflop(Decision d) {
        LegalActions legal = d.legal();
        TableView view = d.view();
        // Equity relative to an even share: 1.0 is an average hand against this many players.
        double relative = d.equity() / d.fairShare();
        double positionBonus = (d.position() - 0.5) * 0.3;
        boolean raised = preflopRaised(view, legal);

        if (!raised) {
            // Fewer opponents means weaker hands are worth playing.
            double openAt = p.get(BotParam.OPEN_AT) + p.get(BotParam.OPEN_PER_OPPONENT) * (d.opponents() - 1)
                    - 0.2 * d.lean() - positionBonus;
            if (relative >= openAt && legal.canRaise()) {
                long open = Math.round(view.currentBet() * p.get(BotParam.OPEN_SIZE));
                return raiseTo(legal, open + limpers(view, legal));
            }
            if (legal.canCheck()) {
                return check();
            }
            // Hard doesn't limp in; Medium limps with hands a little under its opening ones.
            if (!skill.keepsInitiative() && relative >= openAt - p.get(BotParam.LIMP_GAP) && legal.callAmount() * 20 < d.me().stack()) {
                return call();
            }
            return fold();
        }

        double reraiseAt = p.get(BotParam.RERAISE_AT) + p.get(BotParam.RERAISE_PER_OPPONENT) * (d.opponents() - 1)
                - 0.3 * d.lean() - positionBonus;
        if (relative >= reraiseAt && legal.canRaise() && (d.opponents() <= 2 || relative >= reraiseAt + 0.3)) {
            return raiseTo(legal, view.currentBet() * 3);
        }
        if (legal.canCheck()) {
            return check();
        }
        // Calling now also buys the chance to win more on later streets when deep, so it may call
        // slightly under the price of the call.
        double deep = legal.callAmount() * 10 < d.me().stack() ? 0.85 : 1.0;
        double needed = d.priceOfCall() * deep + p.get(BotParam.PREFLOP_CALL_MARGIN) - 0.05 * d.lean()
                - p.get(BotParam.CALL_SLACK);
        return d.equity() >= needed && relative >= p.get(BotParam.PREFLOP_CALL_FLOOR) - 0.15 * d.lean()
                ? call() : fold();
    }

    private Move postflop(Decision d) {
        LegalActions legal = d.legal();
        TableView view = d.view();
        double equity = d.equity();
        boolean river = view.board().size() >= 5;
        boolean headsUp = d.opponents() == 1;
        // Thresholds sit between an even share (fairShare) and a sure win (1).
        double strongAt = above(d.fairShare(), p.get(BotParam.VALUE_BET_AT)) - 0.06 * d.lean();
        double monsterAt = above(d.fairShare(), p.get(BotParam.MONSTER_AT));

        if (legal.canCheck()) {
            if (equity >= strongAt && legal.canRaise()) {
                // Hard sometimes checks a very strong hand to let others bet into it.
                if (skill.setsTraps() && !river && equity >= monsterAt && d.chance(p.get(BotParam.TRAP_RATE) - 0.08 * d.lean())) {
                    return check();
                }
                return bet(d, equity >= monsterAt ? BotParam.BET_SIZE_BIG : BotParam.BET_SIZE_VALUE);
            }
            boolean ledPreflop = skill.keepsInitiative() && preflopAggressorInHand == view.handNumber()
                    && view.board().size() == 3;
            double bluff = (p.get(BotParam.BLUFF_RATE) + 0.1 * d.lean())
                    * (headsUp ? 1 : p.get(BotParam.BLUFF_MULTIWAY));
            if (ledPreflop) {
                bluff += headsUp ? p.get(BotParam.CBET_HEADS_UP) : p.get(BotParam.CBET_MULTIWAY);
            }
            if (skill.playsPosition()) {
                bluff *= 0.6 + 0.8 * d.position();
            }
            if (!river && equity >= 0.3 && skill.readsRanges()) {
                bluff += p.get(BotParam.SEMI_BLUFF); // a semi-bluff: a draw that may improve
            }
            if (legal.canRaise() && d.chance(Math.max(0, bluff))) {
                return bet(d, BotParam.BET_SIZE_BLUFF);
            }
            return check();
        }

        double raiseAt = above(d.fairShare(), p.get(BotParam.RAISE_AT)) - 0.07 * d.lean();
        if (equity >= raiseAt && legal.canRaise()) {
            return raiseTo(legal, view.currentBet() * 2 + view.potTotal() / 2);
        }
        if (skill.readsRanges() && headsUp && !river && legal.canRaise() && equity >= 0.3
                && d.chance(p.get(BotParam.DRAW_RAISE_RATE) + 0.06 * d.lean())) {
            // A raise on a draw: it may win now, and can still improve if called.
            return raiseTo(legal, view.currentBet() * 3);
        }
        double needed = d.priceOfCall() - p.get(BotParam.CALL_MARGIN) - 0.06 * d.lean()
                - p.get(BotParam.CALL_SLACK);
        return equity >= needed ? call() : fold();
    }

    /**
     * Keeps, for the rest of the hand, what each opponent's betting has said: before the flop,
     * raising or calling a raise (more for a bigger raise); after it, betting or raising a street.
     * Hard sees the table only when it acts, so it learns this from the bets it sees then.
     */
    private void remember(TableView view, List<TableView.SeatView> opponents, boolean preflop) {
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
     * The fraction of the weakest starting hands each opponent is unlikely to hold. Only Hard
     * reads this: players still in after the flop rarely hold the worst hands, nor do those who
     * raised or called a raise before it, and someone who bet or raised this street holds a
     * stronger range again, more so the bigger the bet.
     */
    private double[] ranges(TableView view, TableView.SeatView me, List<TableView.SeatView> opponents,
                            boolean preflop) {
        double[] ranges = new double[opponents.size()];
        if (!skill.readsRanges()) {
            return ranges;
        }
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
     * is unlikely to hold. Only Hard reads this: someone who bets into it usually has something
     * on this board, more so on later streets and with bigger bets, someone who raises its own
     * bet more so again, and someone who stayed in has something too, more if they bet an
     * earlier street. Without it Hard called small bets down with hands that were well ahead of
     * a random hand but behind a betting one.
     */
    private double[] boardRanges(TableView view, TableView.SeatView me, List<TableView.SeatView> opponents,
                                 boolean preflop) {
        double[] ranges = new double[opponents.size()];
        if (!skill.readsRanges() || preflop) {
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

    /** Before the flop, whether anyone has raised beyond the big blind. */
    private static boolean preflopRaised(TableView view, LegalActions legal) {
        if (!legal.canRaise()) {
            return legal.callAmount() > 0;
        }
        // Unraised, the minimum raise is one more big blind: the current bet doubled.
        long lastRaise = legal.minRaiseTo() - view.currentBet();
        return view.currentBet() > lastRaise;
    }

    private static long smallestBlind(TableView view) {
        return view.seats().stream().mapToLong(TableView.SeatView::streetBet).filter(b -> b > 0).min().orElse(0)
                * 2;
    }

    /** Chips limpers have put in ahead of an opening raise, so the raise grows with them. */
    private static long limpers(TableView view, LegalActions legal) {
        long callers = view.seats().stream()
                .filter(s -> s.seat() != legal.seat() && s.streetBet() == view.currentBet() && s.streetBet() > 0)
                .count();
        return Math.max(0, callers - 1) * view.currentBet();
    }

    /**
     * 0 (first to act after the flop) to 1 (last to act, on the button): acting later means
     * seeing what the others do first.
     */
    private static double position(TableView view, TableView.SeatView me, List<TableView.SeatView> opponents) {
        if (opponents.isEmpty()) {
            return 1;
        }
        int seats = view.seats().stream().mapToInt(TableView.SeatView::seat).max().orElse(0) + 1;
        List<Integer> distances = new ArrayList<>();
        for (TableView.SeatView o : opponents) {
            distances.add(distanceAfterButton(o.seat(), view.buttonSeat(), seats));
        }
        int mine = distanceAfterButton(me.seat(), view.buttonSeat(), seats);
        long actBefore = distances.stream().filter(x -> x < mine).count();
        return (double) actBefore / opponents.size();
    }

    private static int distanceAfterButton(int seat, int button, int seats) {
        // The seat left of the button acts first after the flop; the button acts last.
        int d = Math.floorMod(seat - button - 1, Math.max(seats, 1));
        return d;
    }

    private Move bet(Decision d, BotParam sizeParam) {
        double fraction = p.get(sizeParam) * (1 + 0.3 * Math.max(0, d.lean()));
        long size = Math.max(1, Math.round(d.pot() * fraction));
        return raiseTo(d.legal(), d.view().currentBet() + size);
    }

    private static Move raiseTo(LegalActions legal, long target) {
        if (!legal.canRaise()) {
            return legal.canCheck() ? check() : call();
        }
        long to = Math.max(legal.minRaiseTo(), Math.min(target, legal.maxRaiseTo()));
        return new Move(ActionType.RAISE, to);
    }

    private static Move check() {
        return new Move(ActionType.CHECK, 0);
    }

    private static Move call() {
        return new Move(ActionType.CALL, 0);
    }

    private static Move fold() {
        return new Move(ActionType.FOLD, 0);
    }

    /** The point {@code share} of the way from an even share of the pot to winning it all. */
    private static double above(double fairShare, double share) {
        return fairShare + share * (1 - fairShare);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
