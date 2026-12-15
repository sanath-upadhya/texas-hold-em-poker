package com.poker.holdem.table.bots.model;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.ParameterizedBot;
import com.poker.holdem.table.practice.BotDifficulty;
import java.time.Duration;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;

/**
 * A practice bot that plays whichever brain its difficulty has. At the start of each hand it asks
 * which brain that is; with Model, and a model loaded on this server, it plays the model for the
 * whole hand ({@link ModelPlay} for its difficulty). Otherwise, and for any decision the model
 * gets wrong or answers too slowly ({@code maxDecisionTime}), it plays its rules bot, which reads
 * the Tuned numbers (or the Rules ones, as {@code BotBrains} says).
 */
public final class ModelBotPolicy implements BotPolicy, ParameterizedBot {

    /** Told each time a decision falls back from the model to the rules bot. */
    public interface Fallbacks {
        void fellBack(BotDifficulty difficulty, String why);
    }

    private final BotDifficulty difficulty;
    private final BotPolicy rules;
    private final Supplier<BotBrain> brain;
    private final Supplier<Optional<BotModel>> model;
    private final long maxNanos;
    private final Fallbacks fallbacks;
    private int hand = Integer.MIN_VALUE;
    private BotModel handModel;

    /**
     * @param rules the rules bot (Tuned or Rules numbers) used without a model; it must also be a
     *     {@link ParameterizedBot}
     */
    public ModelBotPolicy(BotDifficulty difficulty, BotPolicy rules, Supplier<BotBrain> brain,
                          Supplier<Optional<BotModel>> model, Duration maxDecisionTime, Fallbacks fallbacks) {
        if (!(rules instanceof ParameterizedBot)) {
            throw new IllegalArgumentException("The rules bot must read BotParams");
        }
        this.difficulty = difficulty;
        this.rules = rules;
        this.brain = brain;
        this.model = model;
        this.maxNanos = maxDecisionTime.toNanos();
        this.fallbacks = fallbacks;
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        if (view.handNumber() != hand) {
            hand = view.handNumber();
            handModel = brain.get() == BotBrain.MODEL ? model.get().orElse(null) : null;
        }
        if (handModel == null) {
            return rules.decide(view, legal, random);
        }
        long started = System.nanoTime();
        Move move;
        try {
            move = ModelPlay.of(difficulty).decide(handModel, view, legal, random);
        } catch (RuntimeException e) {
            fallbacks.fellBack(difficulty, e.toString());
            return rules.decide(view, legal, random);
        }
        if (System.nanoTime() - started > maxNanos) {
            fallbacks.fellBack(difficulty, "slow");
            return rules.decide(view, legal, random);
        }
        return move;
    }

    /** The numbers the rules bot plays with (the model has none). */
    @Override
    public BotParams params() {
        return ((ParameterizedBot) rules).params();
    }

    /** The model this bot played the given hand with, or null if it played its rules bot (or never acted). */
    public BotModel modelFor(int handNumber) {
        return hand == handNumber ? handModel : null;
    }
}
