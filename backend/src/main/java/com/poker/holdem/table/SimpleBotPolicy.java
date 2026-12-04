package com.poker.holdem.table;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.model.Rank;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A plain, beatable bot: it plays good starting hands, bets made hands, and gives up weak ones
 * when they cost chips. A little randomness keeps it from being fully predictable.
 */
public class SimpleBotPolicy implements BotPolicy {

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        TableView.SeatView me = view.seats().stream()
                .filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow();
        List<Card> hole = me.holeCards();
        int strength = view.board().isEmpty() ? preflopStrength(hole) : postflopStrength(hole, view.board());

        // 0 = weak, 1 = playable, 2 = strong, 3 = very strong
        long pot = Math.max(view.potTotal(), 1);
        boolean cheap = legal.callAmount() * 5 <= pot || legal.callAmount() * 20 <= me.stack() + legal.callAmount();
        if (strength >= 2 && legal.canRaise() && random.nextInt(100) < (strength == 3 ? 80 : 50)) {
            long target = view.currentBet() + pot * (strength == 3 ? 1 : 2) / 3;
            long to = Math.max(legal.minRaiseTo(), Math.min(target, legal.maxRaiseTo()));
            return new Move(ActionType.RAISE, to);
        }
        if (legal.canCheck()) {
            return new Move(ActionType.CHECK, 0);
        }
        if (strength >= 1 || (cheap && random.nextInt(100) < 40)) {
            return new Move(ActionType.CALL, 0);
        }
        return new Move(ActionType.FOLD, 0);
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
