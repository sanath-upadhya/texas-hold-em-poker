package com.poker.holdem.table;

/** The table exists but no server can serve it right now (starting up, moving); try again soon. */
public class TableUnavailableException extends RuntimeException {

    public TableUnavailableException(String message) {
        super(message);
    }
}
