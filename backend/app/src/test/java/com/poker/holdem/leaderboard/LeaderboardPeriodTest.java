package com.poker.holdem.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class LeaderboardPeriodTest {

    // A Friday evening in UTC.
    private static final Instant NOW = Instant.parse("2026-12-04T22:30:00Z");

    @Test
    void weeksRunMondayToMondayInUtc() {
        assertThat(LeaderboardPeriod.WEEK.start(NOW)).isEqualTo(Instant.parse("2026-11-30T00:00:00Z"));
        assertThat(LeaderboardPeriod.WEEK.end(NOW)).isEqualTo(Instant.parse("2026-12-07T00:00:00Z"));
        Instant monday = Instant.parse("2026-12-07T00:00:00Z");
        assertThat(LeaderboardPeriod.WEEK.start(monday)).isEqualTo(monday);
        assertThat(LeaderboardPeriod.WEEK.end(monday)).isEqualTo(Instant.parse("2026-12-14T00:00:00Z"));
    }

    @Test
    void monthsRunFromTheFirst() {
        assertThat(LeaderboardPeriod.MONTH.start(NOW)).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(LeaderboardPeriod.MONTH.end(NOW)).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
    }

    @Test
    void allTimeHasNoBounds() {
        assertThat(LeaderboardPeriod.ALL.start(NOW)).isNull();
        assertThat(LeaderboardPeriod.ALL.end(NOW)).isNull();
    }

    @Test
    void parsesAnyCase() {
        assertThat(LeaderboardPeriod.parse("week")).isEqualTo(LeaderboardPeriod.WEEK);
        assertThat(LeaderboardPeriod.parse(" Month ")).isEqualTo(LeaderboardPeriod.MONTH);
        assertThat(LeaderboardPeriod.parse("ALL")).isEqualTo(LeaderboardPeriod.ALL);
        assertThat(LeaderboardPeriod.parse("year")).isNull();
    }
}
