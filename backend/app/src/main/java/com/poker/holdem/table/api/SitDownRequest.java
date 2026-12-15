package com.poker.holdem.table.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Seats are numbered from 0; {@code buyIn} chips move from the balance to the table. */
public record SitDownRequest(@NotNull @Min(0) Integer seat, @NotNull @Positive Long buyIn) {}
