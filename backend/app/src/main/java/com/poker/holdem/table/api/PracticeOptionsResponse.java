package com.poker.holdem.table.api;

import java.util.List;

/**
 * What a practice table can be set up with. Blinds come from the public stake levels; everyone
 * starts with {@code startingBigBlinds} big blinds of practice chips. A speed with
 * {@code actionSeconds} 0 has no clock.
 */
public record PracticeOptionsResponse(int maxBots, int startingBigBlinds,
                                      List<PracticeDifficultyResponse> difficulties,
                                      List<PracticeBlindsResponse> blinds, List<TableSpeedResponse> speeds) {}
