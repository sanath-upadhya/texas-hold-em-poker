package com.poker.holdem.history;

import java.util.List;

/** A pot in a past hand (0 is the main pot) and who won how much of it. */
public record HandPotResponse(int index, long amount, List<HandPotWinnerResponse> winners) {
}
