package com.poker.holdem.history;

import java.util.List;

/** A page of the user's hands, newest first; {@code hasMore} says if an older page exists. */
public record HandListResponse(List<HandSummaryResponse> hands, boolean hasMore) {
}
