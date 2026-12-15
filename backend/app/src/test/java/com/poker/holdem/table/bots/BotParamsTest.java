package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.table.practice.BotDifficulty;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BotParamsTest {

    @Test
    void everyDifficultyHasAllItsNumbersInsideTheirSafeRanges() {
        for (BotDifficulty d : BotDifficulty.values()) {
            BotParams rules = d.rules();
            BotParam.Family family = d == BotDifficulty.EASY ? BotParam.Family.SIMPLE : BotParam.Family.SMART;
            assertThat(rules.version()).isEqualTo(BotParams.RULES_VERSION);
            for (BotParam param : BotParam.values()) {
                assertThat(rules.has(param)).as("%s %s", d, param).isEqualTo(param.family() == family);
                if (rules.has(param)) {
                    assertThat(rules.get(param)).as("%s %s", d, param).isBetween(param.min(), param.max());
                }
            }
        }
    }

    @Test
    void storedNumbersAreReadBackInsideTheirRangesAndGapsTakeTheBase() {
        BotParams read = BotParams.of(7, Map.of("BLUFF_RATE", 0.9, "OPEN_AT", 1.0, "NOT_A_NUMBER", 3), BotParams.hard());
        assertThat(read.version()).isEqualTo(7);
        assertThat(read.get(BotParam.BLUFF_RATE)).isEqualTo(BotParam.BLUFF_RATE.max());
        assertThat(read.get(BotParam.OPEN_AT)).isEqualTo(1.0);
        assertThat(read.get(BotParam.RAISE_AT)).isEqualTo(BotParams.hard().get(BotParam.RAISE_AT));
        assertThat(read.has(BotParam.EASY_BLUFF)).isFalse();
    }

    @Test
    void changingANumberKeepsItInRangeAndLeavesTheOriginalAlone() {
        BotParams changed = BotParams.medium().with(BotParam.TRAP_RATE, -1);
        assertThat(changed.get(BotParam.TRAP_RATE)).isZero();
        assertThat(BotParams.medium().get(BotParam.TRAP_RATE)).isEqualTo(0.12);
        assertThat(changed.sameNumbers(BotParams.medium())).isFalse();
        assertThat(BotParams.of(3, BotParams.medium().toMap(), BotParams.easy()).has(BotParam.OPEN_AT)).isFalse();
        assertThatThrownBy(() -> BotParams.easy().get(BotParam.OPEN_AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBotKeepsOneHandsNumbersForTheWholeHand() {
        BotParams[] current = {BotParams.hard()};
        ParameterizedBot.PerHand perHand = new ParameterizedBot.PerHand(() -> current[0]);
        assertThat(perHand.forHand(1)).isSameAs(BotParams.hard());
        current[0] = BotParams.hard().with(BotParam.BLUFF_RATE, 0.2).withVersion(2);
        assertThat(perHand.forHand(1).version()).isZero();
        assertThat(perHand.forHand(2).version()).isEqualTo(2);
    }
}
