package com.poker.holdem.table;

/**
 * Where a table actor saves its hands. Real tables write to Postgres; practice tables keep
 * nothing ({@link #none()}).
 */
public interface TablePersistence {

    /**
     * A command was applied during a hand (sequence 0 is the hand's start). Must be saved before
     * players are told, so the hand can be rebuilt after a crash.
     */
    void commandApplied(long tableId, int handNumber, int sequence, LoggedCommand command);

    /** A hand ended: save its history and the stacks, and drop its command log. */
    void handFinished(HandRecord record);

    /** After a hand ended, the player in {@code seat} showed the cards they had kept hidden. */
    void cardsShown(long tableId, int handNumber, int seat);

    static TablePersistence none() {
        return new TablePersistence() {
            @Override
            public void commandApplied(long tableId, int handNumber, int sequence, LoggedCommand command) {}

            @Override
            public void handFinished(HandRecord record) {}

            @Override
            public void cardsShown(long tableId, int handNumber, int seat) {}
        };
    }
}
