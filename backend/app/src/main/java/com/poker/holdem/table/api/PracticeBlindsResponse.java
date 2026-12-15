package com.poker.holdem.table.api;

/** Blinds a practice table can have: those of a public stake level. */
public record PracticeBlindsResponse(String levelId, long smallBlind, long bigBlind) {}
