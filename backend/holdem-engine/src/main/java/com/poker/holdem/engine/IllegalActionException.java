package com.poker.holdem.engine;

/**
 * A command the rules don't allow right now (acting out of turn, checking facing a bet, a raise
 * below the minimum...). The engine throws it before changing anything, so the table is untouched.
 */
public class IllegalActionException extends RuntimeException {

    public IllegalActionException(String message) {
        super(message);
    }
}
