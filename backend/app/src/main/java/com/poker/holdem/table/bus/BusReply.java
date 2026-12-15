package com.poker.holdem.table.bus;

/**
 * The answer to a {@link BusRequest}: the player's view of the table as JSON (a
 * {@code TableStateResponse}), or why it failed.
 *
 * @param error null on success
 * @param message for the player, when it failed
 * @param state JSON, on success
 */
public record BusReply(String id, Error error, String message, String state) {

    public enum Error {
        /** Not allowed by the rules (409). */
        ILLEGAL,
        /** No such table or seat (404). */
        NOT_FOUND,
        /** Bad input (400). */
        INVALID,
        /** The table isn't run by the server that got the request (any more). */
        MOVED
    }

    public static BusReply ok(String id, String state) {
        return new BusReply(id, null, null, state);
    }

    public static BusReply failed(String id, Error error, String message) {
        return new BusReply(id, error, message, null);
    }
}
