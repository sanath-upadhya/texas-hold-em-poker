package com.poker.holdem.table;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.model.Rank;
import com.poker.holdem.table.bots.BotParam;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.ParameterizedBot;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

/**
 * A plain, beatable bot (the Easy practice bot): it plays good starting hands, bets made hands,
 * and gives up weak ones when they cost chips. A little randomness keeps it from being fully
 * predictable.
 *
 * <p>Its style runs from 0 (cautious) to 100 (aggressive); 50 is balanced. Aggressive bots raise
 * more often and bigger, call more loosely, and bluff when nobody has bet; cautious ones raise
 * less, and fold middling hands when calling is expensive.
 */
public class SimpleBotPolicy implements BotPolicy, ParameterizedBot {

    public static final int BALANCED = 50;

    private final int style;
    private final PerHand params;

    public SimpleBotPolicy() {
        this(BALANCED);
    }

    public SimpleBotPolicy(int style) {
        this(style, BotParams::easy);
    }

    /** A bot of this style that plays each hand with the numbers {@code params} gives at its start. */
    public SimpleBotPolicy(int style, Supplier<BotParams> params) {
        if (style < 0 || style > 100) {
            throw new IllegalArgumentException("style must be between 0 and 100");
        }
        this.style = style;
        this.params = new PerHand(params);
    }

    @Override
    public BotParams params() {
        return params.current();
    }

    public int style() {
        return style;
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        TableView.SeatView me = view.seats().stream()
                .filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow();
        BotParams p = params.forHand(view.handNumber());
        List<Card> hole = me.holeCards();
        int strength = view.board().isEmpty() ? preflopStrength(hole) : postflopStrength(hole, view.board());
        // -1 (most cautious) .. 0 (balanced) .. +1 (most aggressive)
        double lean = (style - BALANCED) / 50.0;

        // 0 = weak, 1 = playable, 2 = strong, 3 = very strong
        long pot = Math.max(view.potTotal(), 1);
        boolean cheap = legal.callAmount() * 5 <= pot || legal.callAmount() * 20 <= me.stack() + legal.callAmount();
        int raiseChance = strength == 3
                ? percent(p, BotParam.EASY_RAISE_VERY_STRONG) + (int) Math.round(15 * lean)
                : percent(p, BotParam.EASY_RAISE_STRONG) + (int) Math.round(30 * lean);
        if (strength >= 2 && legal.canRaise() && random.nextInt(100) < raiseChance) {
            return raise(view, legal, pot * (strength == 3 ? 1 : 2) / 3, lean);
        }
        if (lean > 0 && legal.canCheck() && legal.canRaise()
                && random.nextInt(100) < (int) Math.round(p.get(BotParam.EASY_BLUFF) * lean)) {
            // Nobody has bet: an aggressive bot sometimes bets anyway, as a bluff or for value.
            return raise(view, legal, pot / 2, lean);
        }
        if (legal.canCheck()) {
            return new Move(ActionType.CHECK, 0);
        }
        if (strength >= 2) {
            return new Move(ActionType.CALL, 0);
        }
        if (strength == 1) {
            boolean foldsMiddling = lean < 0 && !cheap
                    && random.nextInt(100) < (int) Math.round(-p.get(BotParam.EASY_FOLD_MIDDLING) * lean);
            return new Move(foldsMiddling ? ActionType.FOLD : ActionType.CALL, 0);
        }
        if (cheap && random.nextInt(100) < percent(p, BotParam.EASY_LOOSE_CALL) + (int) Math.round(30 * lean)) {
            return new Move(ActionType.CALL, 0);
        }
        return new Move(ActionType.FOLD, 0);
    }

    private static int percent(BotParams p, BotParam param) {
        return (int) Math.round(p.get(param));
    }

    /** Raises by about {@code size} over the current bet, up to half as much again when aggressive. */
    private static Move raise(TableView view, LegalActions legal, long size, double lean) {
        long target = view.currentBet() + size + Math.round(size * Math.max(0, lean) * 0.5);
        long to = Math.max(legal.minRaiseTo(), Math.min(target, legal.maxRaiseTo()));
        return new Move(ActionType.RAISE, to);
    }

    static int preflopStrength(List<Card> hole) {
        Rank a = hole.get(0).rank();
        Rank b = hole.get(1).rank();
        Rank high = a.compareTo(b) >= 0 ? a : b;
        Rank low = high == a ? b : a;
        boolean pair = a == b;
        boolean suited = hole.get(0).suit() == hole.get(1).suit();
        if (pair && high.value() >= 10 || high == Rank.ACE && low.value() >= 12) {
            return 3;
        }
        if (pair && high.value() >= 7 || high.value() >= 13 && low.value() >= 10) {
            return 2;
        }
        if (pair || (suited && high.value() - low.value() <= 2) || low.value() >= 10 || high == Rank.ACE) {
            return 1;
        }
        return 0;
    }

    static int postflopStrength(List<Card> hole, List<Card> board) {
        List<Card> cards = new ArrayList<>(hole);
        cards.addAll(board);
        HandRank rank = HandEvaluator.evaluate(cards).rank();
        HandRank boardRank = board.size() >= 5 ? HandEvaluator.evaluate(board).rank() : HandRank.HIGH_CARD;
        if (rank.compareTo(HandRank.STRAIGHT) >= 0 && rank.compareTo(boardRank) > 0) {
            return 3;
        }
        if (rank.compareTo(HandRank.TWO_PAIR) >= 0 && rank.compareTo(boardRank) > 0) {
            return 2;
        }
        if (rank == HandRank.ONE_PAIR && boardRank == HandRank.HIGH_CARD) {
            return 1;
        }
        return 0;
    }
}
