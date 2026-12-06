package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.BotLearningProperties;
import org.springframework.stereotype.Service;

/**
 * Which brain each difficulty of bot plays with, and the numbers that gives. Rules: the shipped
 * numbers. Tuned: the newest tuned version ({@link BotParamStore}), or the shipped numbers if it
 * was never tuned. Model isn't built yet, so it plays as Tuned.
 */
@Service
public class BotBrains {

    private final BotLearningProperties props;
    private final BotParamStore store;

    public BotBrains(BotLearningProperties props, BotParamStore store) {
        this.props = props;
        this.store = store;
    }

    public BotBrain brain(BotDifficulty d) {
        return props.brains().get(d);
    }

    /** The numbers a bot of this difficulty plays its next hand with. */
    public BotParams paramsFor(BotDifficulty d) {
        return switch (brain(d)) {
            case RULES -> d.rules();
            case TUNED, MODEL -> store.latestOrRules(d);
        };
    }
}
