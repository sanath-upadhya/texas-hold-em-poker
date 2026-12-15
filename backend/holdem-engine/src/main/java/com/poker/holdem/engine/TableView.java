package com.poker.holdem.engine;

import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.PlayerStatus;
import java.util.List;
import java.util.Optional;

/**
 * The table as one player may see it: everyone's stacks and bets, but only the viewer's own hole
 * cards. {@code street} is null between hands; {@code toActSeat} is -1 when nobody is to act.
 * {@code canShowCards} is true between hands while the viewer may still show the cards they kept
 * hidden in the hand that just ended. {@code history} has the running hand's streets so far (empty
 * between hands); only the bots use it.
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
        Optional<LegalActions> legalActions,
        boolean canShowCards,
        List<StreetHistory> history) {

    /** A view with no betting history (between hands, and in tests). */
    public TableView(int handNumber, int buttonSeat, BettingRound street, List<Card> board, long potTotal,
                     long currentBet, int toActSeat, List<SeatView> seats, Optional<LegalActions> legalActions,
                     boolean canShowCards) {
        this(handNumber, buttonSeat, street, board, potTotal, currentBet, toActSeat, seats, legalActions,
                canShowCards, List.of());
    }

    /**
     * One street of the running hand, for the bots: how many bets and raises it has seen, the chips
     * put in on it (blinds and antes count before the flop), and the seat that bet or raised last
     * ({@code -1} if nobody did).
     */
    public record StreetHistory(BettingRound street, int raises, long chipsIn, int lastAggressor) {}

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
