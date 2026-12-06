package com.poker.holdem.table.bots.model;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.practice.BotDifficulty;
import java.util.Random;

/**
 * How a difficulty plays the model. Hard plays it as trained: each legal action in proportion to
 * the model's scores (softmax). Medium and Easy play a weaker version on purpose: the scores are
 * flattened ({@code temperature} above 1 makes the second-best moves likelier) and now and then
 * ({@code mistakeRate}) they make a plain mistake instead: calling or checking when the model
 * wouldn't, or folding a hand worth playing. They never fold when checking is free.
 */
public record ModelPlay(double temperature, double mistakeRate) {

    public static final ModelPlay HARD = new ModelPlay(1.0, 0.0);
    public static final ModelPlay MEDIUM = new ModelPlay(1.6, 0.08);
    public static final ModelPlay EASY = new ModelPlay(2.5, 0.2);

    public static ModelPlay of(BotDifficulty difficulty) {
        return switch (difficulty) {
            case HARD -> HARD;
            case MEDIUM -> MEDIUM;
            case EASY -> EASY;
        };
    }

    /** Picks an action for the decision from the model's scores. */
    public int pick(float[] logits, boolean[] mask, Random random) {
        if (mistakeRate > 0 && random.nextDouble() < mistakeRate) {
            // A plain mistake: fold if allowed (half the time), else check or call.
            return mask[ModelFeatures.FOLD] && random.nextBoolean() ? ModelFeatures.FOLD : ModelFeatures.CHECK_CALL;
        }
        double top = Double.NEGATIVE_INFINITY;
        for (int a = 0; a < logits.length; a++) {
            if (mask[a]) {
                top = Math.max(top, logits[a] / temperature);
            }
        }
        double[] weights = new double[logits.length];
        double sum = 0;
        for (int a = 0; a < logits.length; a++) {
            weights[a] = mask[a] ? Math.exp(logits[a] / temperature - top) : 0;
            sum += weights[a];
        }
        double r = random.nextDouble() * sum;
        for (int a = 0; a < weights.length; a++) {
            if (weights[a] > 0 && (r -= weights[a]) < 0) {
                return a;
            }
        }
        return ModelFeatures.CHECK_CALL;
    }

    /** The move this way of playing makes with the model at a decision. */
    public BotPolicy.Move decide(BotModel model, TableView view, LegalActions legal, Random random) {
        int action = pick(model.logits(ModelFeatures.of(view, legal)), ModelFeatures.legalMask(legal), random);
        return ModelFeatures.move(view, legal, action);
    }
}
