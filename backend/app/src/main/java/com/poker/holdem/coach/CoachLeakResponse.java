package com.poker.holdem.coach;

import java.util.List;

/**
 * Something to work on.
 *
 * @param code     which leak (the app has the words for each): CALLS_MORE_THAN_RAISES, TOO_MANY_HANDS,
 *                 TOO_MANY_HANDS_EARLY, TOO_FEW_HANDS, RARELY_RERAISES, PASSIVE_AFTER_FLOP, RARELY_CBETS,
 *                 GIVES_UP_ON_FLOP, CALLS_DOWN_TOO_OFTEN
 * @param numbers  the numbers it's based on (the first is the main one)
 * @param examples up to three recent hands where it happened, newest first
 */
public record CoachLeakResponse(String code, List<CoachNumberResponse> numbers, List<CoachExampleResponse> examples) {
}
