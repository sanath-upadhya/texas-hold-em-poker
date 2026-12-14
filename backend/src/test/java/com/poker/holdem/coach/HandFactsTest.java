package com.poker.holdem.coach;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class HandFactsTest {

    /** Builds a hand's moves: seat, street, type, chips put in. */
    static final class Moves {
        final List<CoachHand.Act> acts = new ArrayList<>();

        Moves add(int seat, String street, String type, long amount) {
            acts.add(new CoachHand.Act(seat, street, type, amount));
            return this;
        }
    }

    /** Six seats (0-5), button 5: 0 = SB, 1 = BB, 2 = UTG, 3 = MP/HJ, 4 = CO. */
    static CoachHand hand(int me, Moves moves, List<String> board, String outcome, long net) {
        return new CoachHand(1, false, Instant.parse("2026-12-10T12:00:00Z"), 10, 5, me, List.of(0, 1, 2, 3, 4, 5),
                List.of("As", "Kd"), board, moves.acts, outcome, net);
    }

    static Moves blinds() {
        return new Moves().add(0, "PRE_FLOP", "SMALL_BLIND", 5).add(1, "PRE_FLOP", "BIG_BLIND", 10);
    }

    @Test
    void raiseThenContinuationBet() {
        Moves m = blinds()
                .add(2, "PRE_FLOP", "FOLD", 0).add(3, "PRE_FLOP", "FOLD", 0)
                .add(4, "PRE_FLOP", "RAISE", 30)
                .add(5, "PRE_FLOP", "FOLD", 0).add(0, "PRE_FLOP", "FOLD", 0)
                .add(1, "PRE_FLOP", "CALL", 20)
                .add(1, "FLOP", "CHECK", 0).add(4, "FLOP", "BET", 30).add(1, "FLOP", "FOLD", 0);
        HandFacts me = HandFacts.of(hand(4, m, List.of("Kh", "7d", "2c"), "WON_UNCONTESTED", 45));
        assertThat(me.position()).isEqualTo(Position.LATE);
        assertThat(me.played()).isTrue();
        assertThat(me.raisedPreflop()).isTrue();
        assertThat(me.couldReraise()).isFalse();
        assertThat(me.couldCbet()).isTrue();
        assertThat(me.cbet()).isTrue();
        assertThat(me.betsAfterFlop()).isEqualTo(1);
        assertThat(me.sawFlop()).isTrue();
        assertThat(me.showdown()).isFalse();

        HandFacts bb = HandFacts.of(hand(1, m, List.of("Kh", "7d", "2c"), "FOLDED", -30));
        assertThat(bb.position()).isEqualTo(Position.BLINDS);
        assertThat(bb.played()).isTrue();
        assertThat(bb.raisedPreflop()).isFalse();
        assertThat(bb.couldReraise()).isTrue();
        assertThat(bb.reraised()).isFalse();
        assertThat(bb.facedCbet()).isTrue();
        assertThat(bb.foldedToCbet()).isTrue();
        assertThat(bb.foldedOn()).isEqualTo("FLOP");
        assertThat(bb.sawFlop()).isTrue();
    }

    @Test
    void foldingBeforeTheFlopPlaysNothing() {
        Moves m = blinds().add(2, "PRE_FLOP", "FOLD", 0).add(3, "PRE_FLOP", "RAISE", 30);
        HandFacts me = HandFacts.of(hand(2, m, List.of(), "FOLDED", 0));
        assertThat(me.position()).isEqualTo(Position.EARLY);
        assertThat(me.played()).isFalse();
        assertThat(me.couldReraise()).isFalse();
        assertThat(me.sawFlop()).isFalse();
        assertThat(me.foldedOn()).isEqualTo("PRE_FLOP");
    }

    @Test
    void anAllInBelowTheBetIsACallAndAboveItARaise() {
        Moves m = blinds().add(2, "PRE_FLOP", "RAISE", 30).add(3, "PRE_FLOP", "ALL_IN", 20);
        HandFacts caller = HandFacts.of(hand(3, m, List.of("Kh", "7d", "2c", "9s", "3h"), "SHOWDOWN", -20));
        assertThat(caller.played()).isTrue();
        assertThat(caller.raisedPreflop()).isFalse();
        assertThat(caller.couldReraise()).isTrue();
        assertThat(caller.reraised()).isFalse();
        assertThat(caller.showdown()).isTrue();
        assertThat(caller.wonShowdown()).isFalse();

        Moves shove = blinds().add(2, "PRE_FLOP", "RAISE", 30).add(3, "PRE_FLOP", "ALL_IN", 500);
        HandFacts raiser = HandFacts.of(hand(3, shove, List.of(), "WON_UNCONTESTED", 45));
        assertThat(raiser.raisedPreflop()).isTrue();
        assertThat(raiser.reraised()).isTrue();
    }

    @Test
    void callsAndBetsAfterTheFlopAreCounted() {
        Moves m = blinds().add(2, "PRE_FLOP", "CALL", 10).add(3, "PRE_FLOP", "FOLD", 0)
                .add(4, "PRE_FLOP", "FOLD", 0).add(5, "PRE_FLOP", "FOLD", 0).add(0, "PRE_FLOP", "FOLD", 0)
                .add(1, "PRE_FLOP", "CHECK", 0)
                .add(1, "FLOP", "BET", 10).add(2, "FLOP", "CALL", 10)
                .add(1, "TURN", "BET", 20).add(2, "TURN", "RAISE", 60).add(1, "TURN", "CALL", 40)
                .add(1, "RIVER", "CHECK", 0).add(2, "RIVER", "CHECK", 0);
        HandFacts me = HandFacts.of(hand(2, m, List.of("Kh", "7d", "2c", "9s", "3h"), "SHOWDOWN", 85));
        assertThat(me.played()).isTrue();
        assertThat(me.raisedPreflop()).isFalse();
        assertThat(me.callsAfterFlop()).isEqualTo(1);
        assertThat(me.betsAfterFlop()).isEqualTo(1);
        assertThat(me.couldCbet()).isFalse();
        // The big blind checked its option: no raise, so no continuation bet to face.
        assertThat(me.facedCbet()).isFalse();
        assertThat(me.wonShowdown()).isTrue();
    }

    @Test
    void headsUpTheButtonIsLate() {
        assertThat(Position.of(3, List.of(3, 7), 3)).isEqualTo(Position.LATE);
        assertThat(Position.of(3, List.of(3, 7), 7)).isEqualTo(Position.BLINDS);
    }
}
