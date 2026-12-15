package com.poker.holdem.leaderboard;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/** The stretch of time a leaderboard covers. Weeks start Monday 00:00 UTC, months on the 1st. */
public enum LeaderboardPeriod {
    WEEK,
    MONTH,
    ALL;

    /** When the current period started, or null for all time. */
    public Instant start(Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        return switch (this) {
            case WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ZoneOffset.UTC)
                    .toInstant();
            case MONTH -> today.withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            case ALL -> null;
        };
    }

    /** When the current period ends and the board starts over, or null for all time. */
    public Instant end(Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        return switch (this) {
            case WEEK -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atStartOfDay(ZoneOffset.UTC).toInstant();
            case MONTH -> today.withDayOfMonth(1).plusMonths(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            case ALL -> null;
        };
    }

    /** {@code week}, {@code month} or {@code all}, any case; null if it's none of them. */
    public static LeaderboardPeriod parse(String value) {
        for (LeaderboardPeriod p : values()) {
            if (p.name().equals(value.trim().toUpperCase(Locale.ROOT))) {
                return p;
            }
        }
        return null;
    }
}
