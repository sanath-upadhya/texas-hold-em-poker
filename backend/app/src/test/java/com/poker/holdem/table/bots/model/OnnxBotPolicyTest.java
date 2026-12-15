package com.poker.holdem.table.bots.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.poker.holdem.model.ActionType;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.bots.BotMatch;
import com.poker.holdem.table.practice.BotDifficulty;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The backend runs a model file the way the training code does: a tiny model made by
 * {@code training/scripts/write_feature_fixtures.py} gives the same scores here as in Python for
 * the first decisions of {@code features.jsonl}, and plays only legal moves at a real table.
 */
class OnnxBotPolicyTest {

    private static final Path DIR = Path.of("..", "..", "training", "fixtures");

    @Test
    void scoresDecisionsLikeTheTrainingCode() throws Exception {
        JsonNode answers = JsonMapper.builder().build().readTree(Files.readString(DIR.resolve("tiny-model.json")));
        int rows = answers.get("decisions").asInt();
        List<float[]> got = new ArrayList<>();
        try (OnnxBotPolicy bot = OnnxBotPolicy.load(DIR.resolve("tiny-model.onnx"))) {
            List<JsonNode> hands = ModelFeaturesParityTest.fixtureHands();
            for (int h = 0; h < hands.size() && got.size() < rows; h++) {
                ModelFeaturesParityTest.replay(h, hands.get(h), (where, view, legal, want) -> {
                    if (got.size() < rows) {
                        got.add(bot.logits(view, legal));
                    }
                });
            }
        }
        assertThat(got).hasSize(rows);
        for (int r = 0; r < rows; r++) {
            for (int a = 0; a < ModelFeatures.ACTIONS; a++) {
                assertThat((double) got.get(r)[a]).as("decision %d action %d", r, a)
                        .isCloseTo(answers.get("logits").get(r).get(a).asDouble(), within(1e-5));
            }
        }
    }

    @Test
    void playsWholeMatchesWithLegalMoves() throws Exception {
        try (OnnxBotPolicy bot = OnnxBotPolicy.load(DIR.resolve("tiny-model.onnx"))) {
            // The engine refuses illegal moves, so finishing the match is the check.
            BotMatch.Result r = BotMatch.play(List.<BotPolicy>of(bot, BotDifficulty.EASY.policy(50)), 50, 7);
            assertThat(r.hands()).isEqualTo(100);
            assertThat(r.bbPer100()[0] + r.bbPer100()[1]).isCloseTo(0, within(1e-6));
        }
    }

    @Test
    void neverFoldsWhenItCanCheck() throws Exception {
        try (OnnxBotPolicy bot = OnnxBotPolicy.load(DIR.resolve("tiny-model.onnx"))) {
            List<JsonNode> hands = ModelFeaturesParityTest.fixtureHands();
            Random random = new Random(3);
            for (int h = 0; h < 50; h++) {
                ModelFeaturesParityTest.replay(h, hands.get(h), (where, view, legal, want) -> {
                    for (int i = 0; i < 5; i++) {
                        BotPolicy.Move move = bot.decide(view, legal, random);
                        if (legal.canCheck()) {
                            assertThat(move.type()).as(where).isNotEqualTo(ActionType.FOLD);
                        }
                    }
                });
            }
        }
    }

    @Test
    void aMissingModelFileDoesNotLoad() {
        assertThatThrownBy(() -> OnnxBotPolicy.load(DIR.resolve("missing.onnx"))).isInstanceOf(Exception.class);
    }
}
