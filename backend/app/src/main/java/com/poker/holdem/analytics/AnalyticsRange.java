package com.poker.holdem.analytics;

/** How far back the Analytics tab looks, today included. */
public enum AnalyticsRange {
    WEEK(7),
    MONTH(30),
    QUARTER(90);

    private final int days;

    AnalyticsRange(int days) {
        this.days = days;
    }

    public int days() {
        return days;
    }

    /** The range for {@code days}, or null if it isn't 7, 30 or 90. */
    public static AnalyticsRange ofDays(int days) {
        for (AnalyticsRange r : values()) {
            if (r.days == days) {
                return r;
            }
        }
        return null;
    }
}
