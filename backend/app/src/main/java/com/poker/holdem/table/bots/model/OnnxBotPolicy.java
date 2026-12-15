package com.poker.holdem.table.bots.model;

import ai.onnxruntime.OrtException;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.table.BotPolicy;
import java.nio.file.Path;
import java.util.Random;

/**
 * A bot that always plays a model the given way ({@link ModelPlay}), with no fallback: for
 * matches between bots (the acceptance match, tests). Practice tables use {@link ModelBotPolicy}.
 */
public final class OnnxBotPolicy implements BotPolicy, AutoCloseable {

    private final BotModel model;
    private final ModelPlay play;
    private final boolean ownsModel;

    public OnnxBotPolicy(BotModel model, ModelPlay play) {
        this(model, play, false);
    }

    private OnnxBotPolicy(BotModel model, ModelPlay play, boolean ownsModel) {
        this.model = model;
        this.play = play;
        this.ownsModel = ownsModel;
    }

    /** Loads a model file to play as trained (Hard); closing the bot closes the model. */
    public static OnnxBotPolicy load(Path file) throws OrtException {
        return new OnnxBotPolicy(BotModel.load(file, null), ModelPlay.HARD, true);
    }

    /** The model's scores for the actions (illegal ones included) at this decision. */
    public float[] logits(TableView view, LegalActions legal) {
        return model.logits(ModelFeatures.of(view, legal));
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        return play.decide(model, view, legal, random);
    }

    @Override
    public void close() throws OrtException {
        if (ownsModel) {
            model.close();
        }
    }
}
