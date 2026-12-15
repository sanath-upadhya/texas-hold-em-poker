package com.poker.holdem.table.bots.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.bots.BotMatch;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.practice.BotDifficulty;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The bar a trained model must clear before anyone uses it: over 200,000 duplicate hands on the
 * real engine it has to win at least 10 big blinds per 100 hands against the Hard bots, both
 * heads-up and at a six-handed table of Hard bots with mixed styles. Writes a report either way.
 *
 * <p>Runs only when asked (the "Train bot model" workflow does), with
 * {@code -Dmodel.path=model.onnx}, optionally {@code -Dmodel.report=report.json},
 * {@code -Dmodel.hands=200000} and {@code -Dmodel.hardParams=params.json} (the Hard Tuned numbers
 * as {@code bot_param_sets.params} stores them; the Rules numbers without it).
 */
@EnabledIfSystemProperty(named = "model.path", matches = ".+")
class ModelAcceptanceTest {

    static final double REQUIRED_BB_PER_100 = 10.0;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int[] SIX_MAX_STYLES = {20, 35, 50, 65, 80};

    @Test
    void theModelBeatsTheHardBots() throws Exception {
        Path model = Path.of(System.getProperty("model.path"));
        int hands = Integer.getInteger("model.hands", 200_000);
        long seed = Long.getLong("model.seed", 20261206L);
        BotParams hard = hardParams();
        Instant started = Instant.now();

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("model", model.getFileName().toString());
        report.put("featureVersion", ModelFeatures.VERSION);
        report.put("requiredBbPer100", REQUIRED_BB_PER_100);
        report.put("hardParams", System.getProperty("model.hardParams") == null ? "Rules" : "Tuned");
        report.put("hardParamsVersion", hard.version());

        List<Map<String, Object>> matches = new ArrayList<>();
        try (OnnxBotPolicy bot = OnnxBotPolicy.load(model)) {
            // Half the hands heads-up, half six-handed; each deal is played once per seating.
            matches.add(match("Heads-up vs Hard", List.of(bot, BotDifficulty.HARD.policy(50, () -> hard)),
                    hands / 2 / 2, seed));
            List<BotPolicy> six = new ArrayList<>(List.of(bot));
            for (int style : SIX_MAX_STYLES) {
                six.add(BotDifficulty.HARD.policy(style, () -> hard));
            }
            matches.add(match("Six-handed vs 5 Hard", six, hands / 2 / 6, seed + 1));
        }
        boolean passed = matches.stream().allMatch(m -> (boolean) m.get("passed"));
        report.put("matches", matches);
        report.put("passed", passed);
        report.put("seconds", Duration.between(started, Instant.now()).toSeconds());

        String json = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report);
        System.out.println(json);
        String out = System.getProperty("model.report");
        if (out != null && !out.isBlank()) {
            Files.writeString(Path.of(out), json);
        }
        assertThat(passed).as("model wins at least %s bb/100 in every match", REQUIRED_BB_PER_100).isTrue();
    }

    private static Map<String, Object> match(String name, List<BotPolicy> players, int deals, long seed) {
        BotMatch.Result r = BotMatch.play(players, deals, seed);
        double model = r.bbPer100()[0];
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("hands", r.hands());
        m.put("modelBbPer100", Math.round(model * 100) / 100.0);
        m.put("passed", model >= REQUIRED_BB_PER_100);
        System.out.printf("%s: model %.2f bb/100 over %,d hands%n", name, model, r.hands());
        return m;
    }

    private static BotParams hardParams() throws IOException {
        String file = System.getProperty("model.hardParams");
        if (file == null || file.isBlank()) {
            return BotDifficulty.HARD.rules();
        }
        Map<String, Number> stored = JSON.readValue(Files.readString(Path.of(file)), new TypeReference<>() {});
        return BotParams.of(Integer.getInteger("model.hardParamsVersion", 1), stored, BotDifficulty.HARD.rules());
    }
}
