package com.poker.holdem.table.bots.model;

import java.time.Instant;

/**
 * Where a model came from and how it did in its tests, from its release
 * ({@code training.json}, {@code acceptance.json}). Fields are null when the release didn't say.
 *
 * @param tag the release, e.g. {@code bot-model-v12}
 * @param version the number in the tag (12), shown as "Model v12"
 * @param publishedAt when the release was published
 * @param selfPlayHands hands it trained on by playing itself
 * @param headsUpBbPer100 how it did against Hard heads-up in the acceptance match
 * @param sixHandedBbPer100 how it did against five Hard bots
 * @param testHands hands in the acceptance match
 */
public record ModelInfo(String tag, int version, Instant publishedAt, Long selfPlayHands, Double headsUpBbPer100,
                        Double sixHandedBbPer100, Integer testHands) {

    public static final String TAG_PREFIX = "bot-model-v";

    /** The version in a tag like {@code bot-model-v12}, or -1 for any other tag. */
    public static int versionOf(String tag) {
        if (tag == null || !tag.startsWith(TAG_PREFIX)) {
            return -1;
        }
        try {
            return Integer.parseInt(tag.substring(TAG_PREFIX.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
