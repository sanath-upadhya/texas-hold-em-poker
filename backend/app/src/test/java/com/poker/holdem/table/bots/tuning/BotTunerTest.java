package com.poker.holdem.table.bots.tuning;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.table.bots.BotParam;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.PlayerProfile;
import com.poker.holdem.table.practice.BotDifficulty;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class BotTunerTest {

    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @AfterEach
    void stop() {
        pool.shutdownNow();
    }

    private static Map<BotDifficulty, BotParams> rules() {
        Map<BotDifficulty, BotParams> m = new EnumMap<>(BotDifficulty.class);
        for (BotDifficulty d : BotDifficulty.values()) {
            m.put(d, d.rules());
        }
        return m;
    }

    private BotTuner tuner(double minGain) {
        return new BotTuner(new BotTuner.Settings(100, 3, 60, 60, 1500, 0.1, minGain), pool);
    }

    @Test
    void tooFewHandsSkipTheDifficulty() {
        BotTuner.Result r = tuner(1).tune(new BotTuner.Input(BotDifficulty.HARD, rules(), 99, 5.0,
                PlayerProfile.TYPICAL, 1));
        assertThat(r.outcome()).isEqualTo(BotTuner.Outcome.SKIPPED);
        assertThat(r.detail()).isEqualTo("Not enough hands against people: 99 of 100");
    }

    @Test
    void easyAndMediumOnTargetStayAsTheyAre() {
        BotTuner.Result easy = tuner(1).tune(new BotTuner.Input(BotDifficulty.EASY, rules(), 800, 18.2,
                PlayerProfile.TYPICAL, 1));
        assertThat(easy.outcome()).isEqualTo(BotTuner.Outcome.NO_CHANGE);
        assertThat(easy.detail()).isEqualTo("On target: people win +18.2 bb/100");
        BotTuner.Result medium = tuner(1).tune(new BotTuner.Input(BotDifficulty.MEDIUM, rules(), 800, -2.0,
                PlayerProfile.TYPICAL, 1));
        assertThat(medium.outcome()).isEqualTo(BotTuner.Outcome.NO_CHANGE);
    }

    @Test
    void aKeptChangeListsEveryMovedNumberWithinItsNightlyStep() {
        // Any gain counts here, so the best candidate is kept if it passes the guardrails.
        BotTuner tuner = tuner(-1000);
        BotTuner.Result r = tuner.tune(new BotTuner.Input(BotDifficulty.HARD, rules(), 800, null,
                PlayerProfile.TYPICAL, 42));
        assertThat(r.outcome()).as(r.detail()).isEqualTo(BotTuner.Outcome.CHANGED);
        assertThat(r.changes()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
        for (BotTuner.Change c : r.changes()) {
            assertThat(Math.abs(c.to() - c.from())).isLessThanOrEqualTo(tuner.maxMove(c.param(), c.from()) + 1e-9);
            assertThat(c.to()).isBetween(c.param().min(), c.param().max());
            assertThat(r.params().get(c.param())).isEqualTo(c.to());
        }
        assertThat(r.testResult()).startsWith("Beat v0 by ").endsWith("in 120 test hands");
    }

    @Test
    void candidatesOnlyMoveNumbersTheDifficultyReads() {
        BotTuner tuner = tuner(1);
        Random random = new Random(3);
        for (int i = 0; i < 300; i++) {
            BotParams medium = tuner.mutate(BotDifficulty.MEDIUM, BotParams.medium(), random);
            for (BotParam p : BotTuner.HARD_ONLY) {
                assertThat(medium.get(p)).isEqualTo(BotParams.medium().get(p));
            }
            BotParams hard = tuner.mutate(BotDifficulty.HARD, BotParams.hard(), random);
            assertThat(hard.get(BotParam.LIMP_GAP)).isEqualTo(BotParams.hard().get(BotParam.LIMP_GAP));
            assertThat(hard.sameNumbers(BotParams.hard())).isFalse();
        }
    }

    @Test
    void goalsSayWhichWayToMove() {
        TuningGoal easy = TuningGoal.of(BotDifficulty.EASY);
        assertThat(easy.wantedBotGain(45, 15)).isEqualTo(15); // people win too much: bots should win more
        assertThat(easy.wantedBotGain(5, 15)).isEqualTo(-15);
        assertThat(TuningGoal.of(BotDifficulty.MEDIUM).wantedBotGain(4, 15)).isEqualTo(4);
        assertThat(TuningGoal.of(BotDifficulty.HARD).maximise()).isTrue();
    }
}
