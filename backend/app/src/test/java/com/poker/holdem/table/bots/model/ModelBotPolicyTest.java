package com.poker.holdem.table.bots.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotMatch;
import com.poker.holdem.table.practice.BotDifficulty;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A practice bot plays the model only while its difficulty's brain is Model and a model is loaded,
 * a hand at a time, and plays its rules bot for any move the model fails or is too slow for.
 */
class ModelBotPolicyTest {

    private static BotModel model;

    @BeforeAll
    static void load() throws Exception {
        Path tiny = Path.of("..", "..", "training", "fixtures", "tiny-model.onnx");
        model = BotModel.load(tiny, new ModelInfo("bot-model-v7", 7, null, null, null, null, null));
    }

    @AfterAll
    static void close() throws Exception {
        model.close();
    }

    /** Counts the rules bot's moves. */
    private static final class CountingRules implements BotPolicy, com.poker.holdem.table.bots.ParameterizedBot {
        final BotPolicy inner = BotDifficulty.HARD.policy(50);
        int moves;

        @Override
        public Move decide(TableView view, LegalActions legal, Random random) {
            moves++;
            return inner.decide(view, legal, random);
        }

        @Override
        public com.poker.holdem.table.bots.BotParams params() {
            return ((com.poker.holdem.table.bots.ParameterizedBot) inner).params();
        }
    }

    @Test
    void playsTheModelOnlyWithTheModelBrainAndAModel() {
        CountingRules rules = new CountingRules();
        AtomicReference<BotBrain> brain = new AtomicReference<>(BotBrain.TUNED);
        AtomicReference<Optional<BotModel>> loaded = new AtomicReference<>(Optional.of(model));
        List<String> fellBack = new ArrayList<>();
        ModelBotPolicy bot = new ModelBotPolicy(BotDifficulty.HARD, rules, brain::get, loaded::get,
                Duration.ofSeconds(5), (d, why) -> fellBack.add(why));

        BotMatch.play(List.of(bot, BotDifficulty.EASY.policy(50)), 20, 3);
        int tunedMoves = rules.moves;
        assertThat(tunedMoves).isPositive();

        brain.set(BotBrain.MODEL);
        rules.moves = 0;
        BotMatch.Result r = BotMatch.play(List.of(bot, BotDifficulty.EASY.policy(50)), 20, 3);
        assertThat(r.hands()).isEqualTo(40);
        assertThat(rules.moves).isZero();
        assertThat(fellBack).isEmpty();

        loaded.set(Optional.empty()); // Model picked but none loaded on this server: Tuned plays
        BotMatch.play(List.of(bot, BotDifficulty.EASY.policy(50)), 20, 3);
        assertThat(rules.moves).isPositive();
        assertThat(fellBack).isEmpty();
    }

    @Test
    void aSlowModelFallsBackToTheRulesBot() {
        CountingRules rules = new CountingRules();
        List<String> fellBack = new ArrayList<>();
        ModelBotPolicy bot = new ModelBotPolicy(BotDifficulty.HARD, rules, () -> BotBrain.MODEL,
                () -> Optional.of(model), Duration.ofNanos(1), (d, why) -> fellBack.add(d + " " + why));
        BotMatch.play(List.of(bot, BotDifficulty.EASY.policy(50)), 5, 3);
        assertThat(rules.moves).isPositive();
        assertThat(fellBack).hasSize(rules.moves).allMatch("HARD slow"::equals);
    }

    @Test
    void aFailingModelFallsBackToTheRulesBot() throws Exception {
        BotModel broken = BotModel.load(Path.of("..", "..", "training", "fixtures", "tiny-model.onnx"),
                new ModelInfo("bot-model-v1", 1, null, null, null, null, null));
        broken.close(); // a closed model throws on every move
        CountingRules rules = new CountingRules();
        List<String> fellBack = new ArrayList<>();
        ModelBotPolicy bot = new ModelBotPolicy(BotDifficulty.MEDIUM, rules, () -> BotBrain.MODEL,
                () -> Optional.of(broken), Duration.ofSeconds(5), (d, why) -> fellBack.add(why));
        BotMatch.Result r = BotMatch.play(List.of(bot, BotDifficulty.EASY.policy(50)), 5, 3);
        assertThat(r.hands()).isEqualTo(10);
        assertThat(rules.moves).isPositive();
        assertThat(fellBack).hasSize(rules.moves);
    }

    @Test
    void mediumAndEasyPlayTheModelWithMistakes() {
        float[] logits = {0, 0, 0, 0, 30, 0, 0}; // the model is sure: raise a pot
        boolean[] mask = {true, true, true, true, true, true, true};
        Random random = new Random(5);
        int[] notRaising = new int[3];
        ModelPlay[] plays = {ModelPlay.HARD, ModelPlay.MEDIUM, ModelPlay.EASY};
        for (int i = 0; i < 10_000; i++) {
            for (int p = 0; p < plays.length; p++) {
                if (plays[p].pick(logits, mask, random) != ModelFeatures.RAISE_POT) {
                    notRaising[p]++;
                }
            }
        }
        assertThat(notRaising[0]).isZero();
        assertThat(notRaising[1]).isBetween(600, 1000);  // about 8%
        assertThat(notRaising[2]).isBetween(1700, 2300); // about 20%
        assertThat(ModelPlay.of(BotDifficulty.EASY)).isEqualTo(ModelPlay.EASY);
    }
}
