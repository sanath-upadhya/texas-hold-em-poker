package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.practice.BotDifficulty;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The difficulties must mean something: over many duplicate hands, Hard beats Medium and Medium
 * beats Easy, heads-up and at a full table, whatever their styles.
 */
class BotStrengthSimulationTest {

    private static BotPolicy bot(BotDifficulty difficulty, int style) {
        return difficulty.policy(style);
    }

    @Test
    void mediumBeatsEasyHeadsUp() {
        for (int style : new int[] {10, 50, 90}) {
            BotMatch.Result r = BotMatch.play(
                    List.of(bot(BotDifficulty.MEDIUM, 50), bot(BotDifficulty.EASY, style)), 1500, 11 + style);
            System.out.printf("Medium vs Easy(style %d): %s%n", style, Arrays.toString(r.bbPer100()));
            assertThat(r.bbPer100()[0]).as("Medium vs Easy style %d", style).isGreaterThan(10);
        }
    }

    @Test
    void hardBeatsMediumHeadsUp() {
        for (int style : new int[] {10, 50, 90}) {
            BotMatch.Result r = BotMatch.play(
                    List.of(bot(BotDifficulty.HARD, 50), bot(BotDifficulty.MEDIUM, style)), 1500, 23 + style);
            System.out.printf("Hard vs Medium(style %d): %s%n", style, Arrays.toString(r.bbPer100()));
            assertThat(r.bbPer100()[0]).as("Hard vs Medium style %d", style).isGreaterThan(10);
        }
    }

    @Test
    void hardBeatsEasyHeadsUp() {
        for (int style : new int[] {10, 50, 90}) {
            BotMatch.Result r = BotMatch.play(
                    List.of(bot(BotDifficulty.HARD, 50), bot(BotDifficulty.EASY, style)), 1500, 5 + style);
            System.out.printf("Hard vs Easy(style %d): %s%n", style, Arrays.toString(r.bbPer100()));
            assertThat(r.bbPer100()[0]).as("Hard vs Easy style %d", style).isGreaterThan(10);
        }
    }

    @Test
    void atFullTablesHardWinsMostAndEasyLeast() {
        // Each style once with every difficulty, so style doesn't decide the order.
        for (int style : new int[] {20, 50, 80}) {
            List<BotPolicy> table = List.of(
                    bot(BotDifficulty.HARD, style), bot(BotDifficulty.MEDIUM, style), bot(BotDifficulty.EASY, style),
                    bot(BotDifficulty.HARD, style), bot(BotDifficulty.MEDIUM, style), bot(BotDifficulty.EASY, style));
            double[] w = BotMatch.play(table, 1000, style).bbPer100();
            double hard = (w[0] + w[3]) / 2;
            double medium = (w[1] + w[4]) / 2;
            double easy = (w[2] + w[5]) / 2;
            System.out.printf("Six-handed, all style %d: Hard %.1f, Medium %.1f, Easy %.1f%n", style, hard, medium, easy);
            assertThat(hard).as("style %d", style).isGreaterThan(medium);
            assertThat(medium).as("style %d", style).isGreaterThan(easy);
        }
    }

    @Test
    void atAMixedTableHardWinsMostAndEasyLeast() {
        List<BotPolicy> table = List.of(
                bot(BotDifficulty.HARD, 20), bot(BotDifficulty.MEDIUM, 20), bot(BotDifficulty.EASY, 20),
                bot(BotDifficulty.HARD, 80), bot(BotDifficulty.MEDIUM, 80), bot(BotDifficulty.EASY, 80));
        double[] w = BotMatch.play(table, 1000, 3).bbPer100();
        System.out.printf("Six-handed, styles 20 and 80: %s%n", Arrays.toString(w));
        assertThat(w[0] + w[3]).isGreaterThan(w[1] + w[4]);
        assertThat(w[1] + w[4]).isGreaterThan(w[2] + w[5]);
    }
}
