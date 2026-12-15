package com.poker.holdem.table.bots.tuning;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.support.ApiTestBase;
import com.poker.holdem.table.ClusterProperties;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.bots.BotParam;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.PracticeHandLog;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** The nightly run against a real Postgres, with tiny test matches (rolled back after each test). */
class NightlyTuningTest extends ApiTestBase {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired HandStats stats;
    @Autowired BotParamStore store;
    @Autowired BotSettings settings;
    @Autowired JdbcClient jdbc;
    @Autowired ClusterProperties cluster;

    private static final Instant START = Instant.parse("2026-12-01T04:00:00Z");

    private NightlyTuning tuning;
    private BotBrains brains;

    @BeforeEach
    void setUp() {
        jdbc.sql("DELETE FROM bot_hands").update();
        forgetCache();
        // Tuning seeds its matches from the clock: a fixed time makes every run play the same deals.
        clock.set(START);
        TuningProperties props = new TuningProperties(true, null, 20, 2, 40, 40, 1500, null, -1000.0, 2);
        tuning = new NightlyTuning(props, settings, stats, store, jdbc, clock, cluster);
        brains = new BotBrains(settings, store);
    }

    @AfterEach
    void forgetCache() {
        for (BotDifficulty d : BotDifficulty.values()) {
            store.forget(d);
        }
        settings.forget();
        if (tuning != null) {
            tuning.stop();
        }
    }

    private void practiceHands(BotDifficulty difficulty, int count, long humanNet) {
        PracticeHandLog.StoredHand hand = new PracticeHandLog.StoredHand(PracticeHandLog.FORMAT, 5, 10, "normal", 0,
                List.of(), List.of(
                        new PracticeHandLog.StoredSeat(0, true, null, null, null, null, 1000, 1000 + humanNet,
                                List.of("As", "Kd"), "WON", null),
                        new PracticeHandLog.StoredSeat(1, false, difficulty, 50, BotBrain.RULES, 0, 1000,
                                1000 - humanNet, List.of("2c", "7h"), "FOLDED", null)),
                List.of(new PracticeHandLog.StoredAction(0, "PRE_FLOP", "SMALL_BLIND", 5, 5L),
                        new PracticeHandLog.StoredAction(1, "PRE_FLOP", "BIG_BLIND", 10, 10L),
                        new PracticeHandLog.StoredAction(0, "PRE_FLOP", "RAISE", 25, 30L),
                        new PracticeHandLog.StoredAction(1, "PRE_FLOP", "FOLD", 0, 10L)));
        String json = JSON.writeValueAsString(hand);
        for (int i = 0; i < count; i++) {
            jdbc.sql("""
                    INSERT INTO bot_hands (played_at, big_blind, players, human_net, hand)
                    VALUES (:at, 10, 2, :net, CAST(:hand AS jsonb))""")
                    .param("at", Timestamp.from(clock.instant())).param("net", humanNet).param("hand", json).update();
        }
    }

    @Test
    void eachDifficultyIsTunedSkippedOrLeftAndTheOutcomeRecorded() {
        practiceHands(BotDifficulty.HARD, 30, 10);
        practiceHands(BotDifficulty.MEDIUM, 5, 10);

        List<NightlyTuning.Report> reports = tuning.runAll();

        assertThat(reports).extracting(NightlyTuning.Report::outcome).containsExactly("SKIPPED", "SKIPPED", "CHANGED");
        NightlyTuning.Report hard = reports.get(2);
        assertThat(hard.hands()).isEqualTo(30);
        assertThat(hard.peopleBbPer100()).isEqualTo(100.0); // one big blind a hand
        assertThat(hard.version()).isEqualTo(1);
        assertThat(hard.detail()).startsWith("Changed ").contains("(v1). Beat v0 by ");
        assertThat(jdbc.sql("SELECT COUNT(*) FROM bot_tuning_runs").query(Long.class).single()).isEqualTo(3);

        List<BotParamStore.Version> history = store.history(BotDifficulty.HARD);
        assertThat(history).hasSize(1);
        BotParamStore.Version v1 = history.getFirst();
        assertThat(v1.source()).isEqualTo("TUNING");
        assertThat(v1.handsUsed()).isEqualTo(30);
        assertThat(v1.changes()).isNotEmpty();
        BotParam moved = v1.changes().getFirst().param();
        assertThat(v1.params().get(moved)).isEqualTo(v1.changes().getFirst().to());

        // Hard is on Tuned: its bots now play v1. Easy is on Rules.
        assertThat(brains.brain(BotDifficulty.HARD)).isEqualTo(BotBrain.TUNED);
        assertThat(brains.paramsFor(BotDifficulty.HARD).version()).isEqualTo(1);
        assertThat(brains.paramsFor(BotDifficulty.HARD).get(moved)).isEqualTo(v1.changes().getFirst().to());
        assertThat(brains.paramsFor(BotDifficulty.EASY).version()).isZero();
    }

    @Test
    void aPausedTuningDoesNotRun() {
        practiceHands(BotDifficulty.HARD, 30, 10);
        settings.setTuningPaused(true, null);
        tuning.nightly();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM bot_tuning_runs").query(Long.class).single()).isZero();
    }

    @Test
    void runNowRunsInTheBackgroundAndOnlyOneAtATime() {
        practiceHands(BotDifficulty.HARD, 30, 10);
        java.util.List<Runnable> started = new java.util.ArrayList<>();
        tuning.runStartedRunsOn(started::add);

        assertThat(tuning.startNow()).isTrue();
        assertThat(tuning.runningSince()).isPresent();
        assertThat(tuning.startNow()).as("one at a time").isFalse();
        tuning.nightly();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM bot_tuning_runs").query(Long.class).single())
                .as("the nightly run waits too").isZero();

        started.getFirst().run();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM bot_tuning_runs").query(Long.class).single()).isEqualTo(3);
        assertThat(tuning.runningSince()).isEmpty();
        assertThat(tuning.startNow()).as("free again").isTrue();
    }

    @Test
    void aRunWhoseServerDiedNoLongerBlocks() {
        tuning.runStartedRunsOn(r -> {});
        assertThat(tuning.startNow()).isTrue();
        clock.advance(NightlyTuning.STALE_RUN.plusMinutes(1));
        assertThat(tuning.runningSince()).isEmpty();
        assertThat(tuning.startNow()).isTrue();
    }

    @Test
    void oneServerRunsEachNight() {
        assertThat(tuning.claimRole()).isTrue();
        assertThat(tuning.claimRole()).isFalse();
    }
}
