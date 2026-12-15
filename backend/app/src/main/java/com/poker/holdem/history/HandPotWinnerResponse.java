package com.poker.holdem.history;

/** Chips a seat won from one pot. */
public record HandPotWinnerResponse(int seat, long amount) {
}
