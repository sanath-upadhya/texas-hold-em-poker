package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlayerProfileTest {

    private static PlayerProfile.Action a(String player, String street, String type, Long total) {
        return new PlayerProfile.Action(player, street, type, total);
    }

    @Test
    void tooFewHandsGiveTheTypicalGuess() {
        assertThat(new PlayerProfile.Builder().build()).isEqualTo(PlayerProfile.TYPICAL);
    }

    @Test
    void habitsAreCountedFromTheActions() {
        PlayerProfile.Builder b = new PlayerProfile.Builder();
        // p raises before the flop, bets the flop when checked to, folds to a turn bet.
        List<PlayerProfile.Action> played = List.of(
                a("bot", "PRE_FLOP", "SMALL_BLIND", 5L), a("p", "PRE_FLOP", "BIG_BLIND", 10L),
                a("bot", "PRE_FLOP", "RAISE", 30L), a("p", "PRE_FLOP", "RAISE", 90L), a("bot", "PRE_FLOP", "CALL", 90L),
                a("bot", "FLOP", "CHECK", 0L), a("p", "FLOP", "BET", 60L), a("bot", "FLOP", "CALL", 60L),
                a("bot", "TURN", "BET", 100L), a("p", "TURN", "FOLD", 0L));
        // p folds before the flop.
        List<PlayerProfile.Action> folded = List.of(
                a("p", "PRE_FLOP", "SMALL_BLIND", 5L), a("bot", "PRE_FLOP", "BIG_BLIND", 10L),
                a("p", "PRE_FLOP", "FOLD", 0L));
        for (int i = 0; i < 100; i++) {
            b.addHand(played, Set.of("p"));
            b.addHand(folded, Set.of("p"));
        }
        PlayerProfile profile = b.build();
        assertThat(profile.hands()).isEqualTo(200);
        assertThat(profile.vpip()).isEqualTo(0.5);
        assertThat(profile.pfr()).isEqualTo(0.5);
        assertThat(profile.betWhenChecked()).isEqualTo(0.8); // kept to its sane range (1.0 measured)
        assertThat(profile.foldToBet()).isEqualTo(0.85);
        assertThat(profile.raiseWhenFacing()).isZero();
    }
}
