package com.poker.holdem.table.bots.model;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.table.BotPolicy;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;

/**
 * A bot that plays the trained model ({@code model.onnx} from {@code training/}): builds the
 * decision's {@link ModelFeatures}, asks the model for a score per action, and picks one of the
 * legal actions at random in proportion to the scores (softmax), the way it played in training.
 */
public final class OnnxBotPolicy implements BotPolicy, AutoCloseable {

    private final OrtEnvironment env;
    private final OrtSession session;

    private OnnxBotPolicy(OrtEnvironment env, OrtSession session) {
        this.env = env;
        this.session = session;
    }

    /** Loads a model file; refuses one built for other features. */
    public static OnnxBotPolicy load(Path file) throws OrtException {
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(1);
        OrtSession session = env.createSession(file.toString(), options);
        String version = session.getMetadata().getCustomMetadataValue("feature_version").orElse("?");
        if (!String.valueOf(ModelFeatures.VERSION).equals(version)) {
            session.close();
            throw new IllegalArgumentException("Model reads feature version " + version + ", this code builds "
                    + ModelFeatures.VERSION);
        }
        return new OnnxBotPolicy(env, session);
    }

    /** The model's scores for the actions (illegal ones included) at this decision. */
    public float[] logits(TableView view, LegalActions legal) {
        double[] f = ModelFeatures.of(view, legal);
        float[][] input = new float[1][f.length];
        for (int i = 0; i < f.length; i++) {
            input[0][i] = (float) f[i];
        }
        try (OnnxTensor tensor = OnnxTensor.createTensor(env, input);
             OrtSession.Result out = session.run(Map.of("features", tensor), java.util.Set.of("logits"))) {
            return ((float[][]) out.get("logits").orElseThrow().getValue())[0];
        } catch (OrtException e) {
            throw new IllegalStateException("Model failed", e);
        }
    }

    @Override
    public Move decide(TableView view, LegalActions legal, Random random) {
        float[] logits = logits(view, legal);
        boolean[] mask = ModelFeatures.legalMask(legal);
        double top = Double.NEGATIVE_INFINITY;
        for (int a = 0; a < logits.length; a++) {
            if (mask[a]) {
                top = Math.max(top, logits[a]);
            }
        }
        double[] weights = new double[logits.length];
        double sum = 0;
        for (int a = 0; a < logits.length; a++) {
            weights[a] = mask[a] ? Math.exp(logits[a] - top) : 0;
            sum += weights[a];
        }
        double r = random.nextDouble() * sum;
        int pick = ModelFeatures.CHECK_CALL;
        for (int a = 0; a < weights.length; a++) {
            if (weights[a] > 0 && (r -= weights[a]) < 0) {
                pick = a;
                break;
            }
        }
        return ModelFeatures.move(view, legal, pick);
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }
}
