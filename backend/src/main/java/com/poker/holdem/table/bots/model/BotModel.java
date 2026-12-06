package com.poker.holdem.table.bots.model;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * A trained model file ({@code model.onnx} from {@code training/}) loaded with ONNX Runtime. It
 * answers a score per action ({@link ModelFeatures}) for a decision's features. Safe to use from
 * several tables' threads at once.
 */
public final class BotModel implements AutoCloseable {

    private final OrtEnvironment env;
    private final OrtSession session;
    private final ModelInfo info;

    private BotModel(OrtEnvironment env, OrtSession session, ModelInfo info) {
        this.env = env;
        this.session = session;
        this.info = info;
    }

    /** Loads a model file; refuses one built for other features. */
    public static BotModel load(Path file, ModelInfo info) throws OrtException {
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(1);
        OrtSession session = env.createSession(file.toString(), options);
        String version = session.getMetadata().getCustomMetadataValue("feature_version").orElse("?");
        if (!String.valueOf(ModelFeatures.VERSION).equals(version)) {
            session.close();
            throw new IllegalArgumentException("The model reads feature version " + version
                    + ", this server builds version " + ModelFeatures.VERSION);
        }
        return new BotModel(env, session, info);
    }

    public ModelInfo info() {
        return info;
    }

    /** The model's score for each action (illegal ones included). */
    public float[] logits(double[] features) {
        float[][] input = new float[1][features.length];
        for (int i = 0; i < features.length; i++) {
            input[0][i] = (float) features[i];
        }
        try (OnnxTensor tensor = OnnxTensor.createTensor(env, input);
             OrtSession.Result out = session.run(Map.of("features", tensor), Set.of("logits"))) {
            return ((float[][]) out.get("logits").orElseThrow().getValue())[0];
        } catch (OrtException e) {
            throw new IllegalStateException("The model failed to answer", e);
        }
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }
}
