package com.poker.holdem.table;

/** This server no longer owns the table (another one took it over); nothing was written. */
public class LeaseLostException extends RuntimeException {

    private final long tableId;

    public LeaseLostException(long tableId) {
        super("Table " + tableId + " moved to another server; try again in a few seconds");
        this.tableId = tableId;
    }

    public long tableId() {
        return tableId;
    }
}
