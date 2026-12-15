package com.poker.holdem.admin;

/** A seat the player holds, with the chips in front of them (as of the last finished hand). */
public record AdminSeatResponse(long tableId, String tableName, boolean privateTable, long stack) {
}
