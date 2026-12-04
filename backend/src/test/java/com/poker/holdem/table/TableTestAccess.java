package com.poker.holdem.table;

/** Lets tests in other packages reach a table's actor, e.g. to start a hand with a known deck. */
public final class TableTestAccess {

    private TableTestAccess() {}

    public static TableActor actor(TableService service, long tableId) {
        return service.actor(tableId);
    }
}
