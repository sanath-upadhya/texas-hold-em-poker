package com.poker.holdem.table.api;

import java.util.List;

/**
 * A table as the viewer may see it. {@code street} is WAITING between hands, else PRE_FLOP, FLOP,
 * TURN, RIVER or SHOWDOWN. {@code toActSeat} and {@code yourSeat} are -1 when there is none.
 * {@code actionClock} counts down the turn of the person to act.
 */
public record TableStateResponse(
        long tableId, String name, long smallBlind, long bigBlind, int maxSeats, int handNumber,
        int buttonSeat, String street, List<String> board, long potTotal, long currentBet, int toActSeat,
        int yourSeat, List<SeatResponse> seats, LegalActionsResponse legalActions,
        ActionClockResponse actionClock) {}
