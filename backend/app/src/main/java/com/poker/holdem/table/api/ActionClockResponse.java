package com.poker.holdem.table.api;

/**
 * The clock of the person to act, in seat {@code seat} (-1 when none is running: between hands,
 * or a bot is thinking). {@code actionMsLeft} counts down first, then {@code timeBankMsLeft};
 * when both reach zero the player folds (or checks).
 */
public record ActionClockResponse(int seat, long actionMsLeft, long timeBankMsLeft) {}
