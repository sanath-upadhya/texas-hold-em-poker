package com.poker.holdem.table;

import java.util.UUID;

/** Who may see and play at a table: everyone at public tables, members only at private ones. */
@FunctionalInterface
public interface TableAccess {

    /** Every table open to everyone (no private tables). */
    TableAccess ANYONE = (tableId, userId) -> true;

    boolean allows(long tableId, UUID userId);
}
