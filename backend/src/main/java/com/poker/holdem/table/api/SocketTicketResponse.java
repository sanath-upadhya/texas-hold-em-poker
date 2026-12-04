package com.poker.holdem.table.api;

/** A one-time ticket to open the table WebSocket: connect to {@code /ws?ticket=...} within the time given. */
public record SocketTicketResponse(String ticket, long expiresInSeconds) {}
