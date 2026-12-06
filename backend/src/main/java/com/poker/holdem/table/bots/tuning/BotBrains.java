package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.practice.BotDifficulty;
import org.springframework.stereotype.Service;

/**
 * Which brain each difficulty of bot plays with, and the numbers that gives. Rules: the shipped
 * numbers. Tuned: the newest tuned version ({@link BotParamStore}), or the shipped numbers if it
 * was never tuned. Model: the trained model ({@code ModelBotPolicy}), whose rules bot (used
 * whenever the model is missing or fails) reads the Tuned numbers.
 */
@Service
public class BotBrains {

    private final BotSettings settings;
    private final BotParamStore store;

    public BotBrains(BotSettings settings, BotParamStore store) {
        this.settings = settings;
        this.store = store;
    }

    /** The brain an admin picked (Bots tab), else {@code app.bot-learning.brains}. */
    public BotBrain brain(BotDifficulty d) {
        return settings.brain(d);
    }

    /** The numbers a bot of this difficulty plays its next hand with. */
    public BotParams paramsFor(BotDifficulty d) {
        return switch (brain(d)) {
            case RULES -> d.rules();
            case TUNED, MODEL -> store.latestOrRules(d);
        };
    }
}
