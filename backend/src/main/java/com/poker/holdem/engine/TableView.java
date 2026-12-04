package com.poker.holdem.engine;

import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.PlayerStatus;
import java.util.List;
import java.util.Optional;

/**
 * The table as one player may see it: everyone's stacks and bets, but only the viewer's own hole
 * cards. {@code street} is null between hands; {@code toActSeat} is -1 when nobody is to act.
 */
public record TableView(
        int handNumber,
        int buttonSeat,
        BettingRound street,
        List<Card> board,
        long potTotal,
        long currentBet,
        int toActSeat,
        List<SeatView> seats,
        Optional<LegalActions> legalActions) {

    /** {@code status} is null for a seat not dealt into the current hand. */
    public record SeatView(
            int seat,
            String playerId,
            String name,
            long stack,
            boolean sittingOut,
            PlayerStatus status,
            long streetBet,
            List<Card> holeCards) {}
}
