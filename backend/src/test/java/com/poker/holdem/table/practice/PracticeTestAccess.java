package com.poker.holdem.table.practice;

import com.poker.holdem.table.TableActor;

/** Lets tests in other packages reach a practice table's actor. */
public final class PracticeTestAccess {

    private PracticeTestAccess() {}

    public static TableActor actor(PracticeTables practice, long tableId) {
        return practice.actor(tableId);
    }
}
