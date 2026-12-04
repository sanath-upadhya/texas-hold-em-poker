package com.poker.holdem.table.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

public record SitDownRequest(@Min(0) int seat, @Positive long buyIn) {}
