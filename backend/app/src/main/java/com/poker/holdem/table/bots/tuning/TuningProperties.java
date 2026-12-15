package com.poker.holdem.table.bots.tuning;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nightly bot tuning, under {@code app.bot-learning.tuning}. The schedule itself is
 * {@code app.bot-learning.tuning.cron} (UTC), read by {@link NightlyTuning}.
 *
 * @param enabled whether tuning runs at all
 * @param window how far back hands are read
 * @param minHands fewest hands against people (every bot that difficulty) to tune a difficulty
 * @param candidates settings tried per difficulty each night
 * @param testDeals deals per candidate against the typical person (each played twice)
 * @param confirmDeals deals for the fresh-cards check of the best candidate
 * @param orderDeals deals for each Hard &gt; Medium &gt; Easy check
 * @param maxStep largest move of one number in a night, as a share of its value
 * @param minGain how much a Hard candidate must win over today's settings (bb/100) to be kept
 * @param threads threads the test matches use (kept low so tables stay quick)
 */
@ConfigurationProperties("app.bot-learning.tuning")
public record TuningProperties(Boolean enabled, Duration window, Integer minHands, Integer candidates,
                               Integer testDeals, Integer confirmDeals, Integer orderDeals, Double maxStep,
                               Double minGain, Integer threads) {

    public TuningProperties {
        enabled = enabled == null || enabled;
        window = window == null ? Duration.ofDays(7) : window;
        minHands = minHands == null ? 500 : minHands;
        candidates = candidates == null ? 16 : candidates;
        testDeals = testDeals == null ? 5_000 : testDeals;
        confirmDeals = confirmDeals == null ? 10_000 : confirmDeals;
        orderDeals = orderDeals == null ? 1_500 : orderDeals;
        maxStep = maxStep == null ? 0.1 : maxStep;
        minGain = minGain == null ? 1.0 : minGain;
        threads = threads == null ? 2 : threads;
        if (candidates < 1 || testDeals < 1 || confirmDeals < 1 || orderDeals < 1 || threads < 1
                || maxStep <= 0 || maxStep > 0.5) {
            throw new IllegalArgumentException("app.bot-learning.tuning: sizes must be positive, max-step at most 0.5");
        }
    }

    public BotTuner.Settings settings() {
        return new BotTuner.Settings(minHands, candidates, testDeals, confirmDeals, orderDeals, maxStep, minGain);
    }
}
