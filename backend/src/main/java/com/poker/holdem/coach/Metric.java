package com.poker.holdem.coach;

/**
 * A number the Coach shows, with the range most winning players sit in ({@code low}..{@code high})
 * and how many chances ({@code minSample}) it needs before it means much. Rates are percentages;
 * AGGRESSION is bets and raises per call after the flop.
 */
public enum Metric {
    VPIP(20, 30, 30),
    PFR(15, 24, 30),
    THREE_BET(5, 10, 30),
    AGGRESSION(2.0, 3.5, 30),
    CBET(55, 75, 15),
    FOLD_TO_CBET(35, 50, 15),
    WTSD(25, 32, 30),
    WSD(48, 56, 10);

    public final double low;
    public final double high;
    public final int minSample;

    Metric(double low, double high, int minSample) {
        this.low = low;
        this.high = high;
        this.minSample = minSample;
    }
}
