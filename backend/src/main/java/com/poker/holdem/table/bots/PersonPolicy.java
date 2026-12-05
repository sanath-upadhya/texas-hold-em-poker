package com.poker.holdem.table.bots;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.PlayerStatus;
import com.poker.holdem.table.BotPolicy;
import java.util.List;
import java.util.Random;

/**
 * Plays like a {@link PlayerProfile}: it plays and raises the share of starting hands the profile
 * says, and after the flop bets, folds and raises about as often, choosing which hands by how
 * strong they are (with some noise, as people misjudge too). Only for tuning: nightly tuning tries
 * bot settings against it, so they fit how people really play. Never seated at a real table.
 */
public final class PersonPolicy implements BotPolicy {

    private static final int SAMPLES = 120;

    private final PlayerProfile profile;

    public PersonPolicy(PlayerProfile profile) {
        this.profile = profile;
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        TableView.SeatView me = view.seats().stream()
                .filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow();
        boolean preflop = view.street() == BettingRound.PRE_FLOP || view.board().isEmpty();
        return preflop ? preflop(view, legal, me, random) : postflop(view, legal, me, random);
    }

    private Move preflop(TableView view, LegalActions legal, TableView.SeatView me, Random random) {
        double strength = Equity.startingStrength(me.holeCards().get(0), me.holeCards().get(1))
                + random.nextGaussian() * 0.05;
        // Unraised, the minimum raise is one more big blind: the current bet doubled.
        boolean raised = legal.canRaise() ? view.currentBet() > legal.minRaiseTo() - view.currentBet()
                : legal.callAmount() > 0;
        double raiseShare = raised ? profile.pfr() * 0.3 : profile.pfr();
        double playShare = raised ? profile.vpip() * 0.6 : profile.vpip();
        if (strength >= 1 - raiseShare && legal.canRaise()) {
            return raiseTo(legal, view.currentBet() * 3);
        }
        if (legal.canCheck()) {
            return new Move(ActionType.CHECK, 0);
        }
        return strength >= 1 - playShare ? new Move(ActionType.CALL, 0) : new Move(ActionType.FOLD, 0);
    }

    private Move postflop(TableView view, LegalActions legal, TableView.SeatView me, Random random) {
        List<TableView.SeatView> opponents = view.seats().stream()
                .filter(s -> s.seat() != me.seat())
                .filter(s -> s.status() == PlayerStatus.ACTIVE || s.status() == PlayerStatus.ALL_IN)
                .toList();
        double equity = Equity.estimate(me.holeCards(), view.board(), new double[opponents.size()], SAMPLES, random);
        double fairShare = 1.0 / (opponents.size() + 1);
        // 0 (hopeless) .. 0.5 (an average holding) .. 1 (twice an even share or better), plus noise.
        double strength = Math.min(1, equity / fairShare / 2) + random.nextGaussian() * 0.1;
        long pot = Math.max(view.potTotal(), 1);
        if (legal.canCheck()) {
            if (strength >= 1 - profile.betWhenChecked() && legal.canRaise()) {
                return raiseTo(legal, view.currentBet() + Math.round(pot * 0.6));
            }
            return new Move(ActionType.CHECK, 0);
        }
        if (strength >= 1 - profile.raiseWhenFacing() && legal.canRaise()) {
            return raiseTo(legal, view.currentBet() * 2 + pot / 2);
        }
        return strength < profile.foldToBet() ? new Move(ActionType.FOLD, 0) : new Move(ActionType.CALL, 0);
    }

    private static Move raiseTo(LegalActions legal, long target) {
        if (!legal.canRaise()) {
            return legal.canCheck() ? new Move(ActionType.CHECK, 0) : new Move(ActionType.CALL, 0);
        }
        return new Move(ActionType.RAISE, Math.max(legal.minRaiseTo(), Math.min(target, legal.maxRaiseTo())));
    }
}
