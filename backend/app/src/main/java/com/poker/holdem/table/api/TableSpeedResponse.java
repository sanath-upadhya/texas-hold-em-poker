package com.poker.holdem.table.api;

/** A clock speed players can pick in the lobby: seconds per decision and each player's time bank. */
public record TableSpeedResponse(String id, String name, long actionSeconds, long timeBankSeconds) {}
