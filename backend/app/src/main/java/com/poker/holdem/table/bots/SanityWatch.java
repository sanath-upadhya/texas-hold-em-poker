package com.poker.holdem.table.bots;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.table.BotPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Watches a bot for moves no sensible player makes: folding when checking is free, or folding a
 * full house or better on the river (one the board doesn't already give everyone). Tuning plays a
 * candidate through this and rejects it on any such move.
 */
public final class SanityWatch implements BotPolicy {

    private final BotPolicy bot;
    private int decisions;
    private final List<String> mistakes = new ArrayList<>();

    public SanityWatch(BotPolicy bot) {
        this.bot = bot;
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        Move move = bot.decide(view, legal, random);
        decisions++;
        if (move.type() == ActionType.FOLD) {
            if (legal.canCheck()) {
                mistakes.add("folded when checking was free");
            } else if (view.board().size() == 5 && foldsAMonster(view, legal)) {
                mistakes.add("folded a full house or better on the river");
            }
        }
        return move;
    }

    private static boolean foldsAMonster(TableView view, LegalActions legal) {
        TableView.SeatView me = view.seats().stream()
                .filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow();
        List<Card> cards = new ArrayList<>(me.holeCards());
        cards.addAll(view.board());
        HandRank mine = HandEvaluator.evaluate(cards).rank();
        HandRank board = HandEvaluator.evaluate(view.board()).rank();
        return mine.compareTo(HandRank.FULL_HOUSE) >= 0 && mine.compareTo(board) > 0;
    }

    public int decisions() {
        return decisions;
    }

    /** What went wrong, one line per mistake. */
    public List<String> mistakes() {
        return List.copyOf(mistakes);
    }
}
