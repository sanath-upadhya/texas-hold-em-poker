package com.poker.holdem.table.bus;

/**
 * A request for the server that runs a table, from the server a player is connected to.
 *
 * @param id unique per request, to match the reply
 * @param from the asking server's node id (where the reply goes)
 * @param op what to do, one of {@link Op}
 * @param userId the player (a user id)
 * @param seat for {@code SIT_DOWN}
 * @param amount the buy-in for {@code SIT_DOWN}, the "raise to" total for {@code ACT}
 * @param action the action type for {@code ACT}
 *     ({@code PRACTICE_REBUY} and {@code PRACTICE_END} are for practice tables only)
 */
public record BusRequest(String id, String from, long tableId, Op op, String userId, Integer seat, Long amount,
                         String action) {

    public enum Op { STATE, SIT_DOWN, STAND_UP, SIT_OUT, SIT_IN, ACT, SHOW_CARDS, PRACTICE_REBUY, PRACTICE_END, PRACTICE_COACH }
}
