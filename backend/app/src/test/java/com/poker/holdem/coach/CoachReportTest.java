package com.poker.holdem.coach;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CoachReportTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z"); // a Monday

    /**
     * A loose, passive player: from early position (seat 2) they call the big blind in 2 hands of
     * every 3 and never raise; the third they fold.
     */
    private static List<HandFacts> loosePassive(int count) {
        List<HandFacts> facts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            HandFactsTest.Moves m = HandFactsTest.blinds();
            CoachHand h;
            Instant at = NOW.minus(Duration.ofHours(i));
            if (i % 3 == 2) {
                m.add(2, "PRE_FLOP", "FOLD", 0);
                h = new CoachHand(i + 1, false, at, 10, 5, 2, List.of(0, 1, 2, 3, 4, 5), List.of("7c", "2d"),
                        List.of(), m.acts, "FOLDED", 0);
            } else {
                m.add(2, "PRE_FLOP", "CALL", 10).add(1, "PRE_FLOP", "CHECK", 0)
                        .add(1, "FLOP", "BET", 20).add(2, "FLOP", "CALL", 20)
                        .add(1, "TURN", "BET", 40).add(2, "TURN", "CALL", 40)
                        .add(1, "RIVER", "CHECK", 0).add(2, "RIVER", "CHECK", 0);
                h = new CoachHand(i + 1, i % 2 == 0, at, 10, 5, 2, List.of(0, 1, 2, 3, 4, 5), List.of("Kc", "9d"),
                        List.of("Ah", "7d", "2c", "9s", "3h"), m.acts, "SHOWDOWN", i % 4 == 0 ? 75 : -70);
            }
            facts.add(HandFacts.of(h));
        }
        return facts;
    }

    @Test
    void namesTheStyleAndTheLeaksWithExampleHands() {
        List<HandFacts> facts = loosePassive(60);
        CoachReportResponse page = CoachReport.build("BOTH", "90", facts, facts, List.of(), facts, NOW);

        assertThat(page.hands()).isEqualTo(60);
        assertThat(page.style()).isEqualTo("LOOSE_PASSIVE");
        CoachNumberResponse vpip = page.numbers().getFirst();
        assertThat(vpip.key()).isEqualTo("VPIP");
        assertThat(vpip.value()).isEqualTo(66.7);
        assertThat(vpip.enough()).isTrue();
        assertThat(page.numbers().get(1).value()).isZero();

        assertThat(page.leaks()).extracting(CoachLeakResponse::code)
                .containsExactly("CALLS_MORE_THAN_RAISES", "TOO_MANY_HANDS_EARLY", "CALLS_DOWN_TOO_OFTEN");
        CoachLeakResponse first = page.leaks().getFirst();
        assertThat(first.examples()).hasSize(3).allSatisfy(e -> {
            assertThat(e.net()).isNegative();
            assertThat(e.position()).isEqualTo(Position.EARLY);
            assertThat(e.showdown()).isTrue();
        });
        // Newest first.
        assertThat(first.examples().get(0).playedAt()).isAfter(first.examples().get(1).playedAt());

        assertThat(page.seats()).extracting(CoachNumberResponse::key)
                .containsExactly("EARLY", "MIDDLE", "LATE", "BLINDS");
        assertThat(page.seats().getFirst().value()).isEqualTo(66.7);
        assertThat(page.compare().real().hands()).isEqualTo(60);
        assertThat(page.compare().practice().hands()).isZero();
        assertThat(page.compare().practice().bb100()).isNull();
    }

    @Test
    void saysLittleBelowTheMinimumHands() {
        List<HandFacts> facts = loosePassive(CoachReport.MIN_HANDS - 1);
        CoachReportResponse page = CoachReport.build("REAL", "30", facts, facts, List.of(), facts, NOW);
        assertThat(page.style()).isNull();
        assertThat(page.leaks()).isEmpty();
        assertThat(page.strengths()).isEmpty();
        assertThat(page.numbers()).hasSize(Metric.values().length);
    }

    @Test
    void theTrendHasTwelveWeeksEndingThisWeek() {
        List<HandFacts> facts = loosePassive(30);
        List<CoachWeekResponse> trend = CoachReport.build("REAL", "90", facts, facts, List.of(), facts, NOW).trend();
        assertThat(trend).hasSize(12);
        assertThat(trend.getLast().weekStart()).isEqualTo(LocalDate.parse("2026-12-14"));
        assertThat(trend.getFirst().weekStart()).isEqualTo(LocalDate.parse("2026-09-28"));
        // Hands from the last 30 hours: 12 today (Monday), 18 last week.
        assertThat(trend.getLast().hands()).isEqualTo(13);
        assertThat(trend.get(10).hands()).isEqualTo(17);
        assertThat(trend.getFirst().hands()).isZero();
        assertThat(trend.getFirst().vpip()).isNull();
    }

    @Test
    void strengthsAreNumbersInTheWinningRange() {
        CoachNumberResponse good = new CoachNumberResponse("VPIP", 25.0, 100, true, 20, 30);
        CoachNumberResponse edge = new CoachNumberResponse("PFR", 15.0, 100, true, 15, 24);
        CoachNumberResponse bad = new CoachNumberResponse("WTSD", 40.0, 100, true, 25, 32);
        CoachNumberResponse few = new CoachNumberResponse("CBET", 60.0, 3, false, 55, 75);
        assertThat(CoachReport.strengths(List.of(bad, edge, few, good))).containsExactly("VPIP", "PFR");
    }
}
