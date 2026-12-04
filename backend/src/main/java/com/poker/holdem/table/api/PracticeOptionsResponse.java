package com.poker.holdem.table.api;

import com.poker.holdem.table.practice.BotDifficulty;
import java.util.List;

/**
 * What a practice table can be set up with. Blinds come from the public stake levels; everyone
 * starts with {@code startingBigBlinds} big blinds of practice chips. A speed with
 * {@code actionSeconds} 0 has no clock.
 */
public record PracticeOptionsResponse(int maxBots, int startingBigBlinds, List<Difficulty> difficulties,
                                      List<Blinds> blinds, List<TableSpeedResponse> speeds) {

    /** {@code available} is false for difficulties that can't be picked yet. */
    public record Difficulty(BotDifficulty id, String name, boolean available) {}

    public record Blinds(String levelId, long smallBlind, long bigBlind) {}
}
