package com.poker.holdem.table.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * A table as the viewer may see it. {@code street} is WAITING between hands, else PRE_FLOP, FLOP,
 * TURN, RIVER or SHOWDOWN. {@code toActSeat} and {@code yourSeat} are -1 when there is none.
 * {@code actionClock} counts down the turn of the person to act. {@code speedName} names the
 * table's clock speed ("Turbo"), with {@code actionSeconds} per decision and a
 * {@code timeBankSeconds} time bank. {@code canShowCards} is true between hands while the viewer
 * may still show the cards they kept hidden in the hand that just ended. {@code practice} is true
 * at a practice table (free practice chips against bots; an {@code actionSeconds} of 0 means no
 * clock). {@code privateTable} is true at a private table (one a player opened and invites
 * friends to with a link; see {@code /api/private-tables}).
 */
public record TableStateResponse(
        long tableId, String name, long smallBlind, long bigBlind, int maxSeats, int handNumber,
        int buttonSeat, String street, List<String> board, long potTotal, long currentBet, int toActSeat,
        int yourSeat, List<SeatResponse> seats, LegalActionsResponse legalActions,
        ActionClockResponse actionClock, String speed, String speedName, long actionSeconds,
        long timeBankSeconds, boolean canShowCards, boolean practice, boolean privateTable,
        @Schema(nullable = true, types = {"object", "null"}) CoachResponse coach) {}
