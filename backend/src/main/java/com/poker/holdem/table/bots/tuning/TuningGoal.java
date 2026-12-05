package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.practice.BotDifficulty;

/**
 * What tuning aims for with each difficulty, as people's win rate against it in big blinds per 100
 * hands: Easy stays beatable (people win 10 to 30), Medium is about even (-3 to 3), Hard wins as
 * much as it can (no band: {@link #maximise()}).
 */
public record TuningGoal(Double peopleMin, Double peopleMax) {

    public static TuningGoal of(BotDifficulty difficulty) {
        return switch (difficulty) {
            case EASY -> new TuningGoal(10.0, 30.0);
            case MEDIUM -> new TuningGoal(-3.0, 3.0);
            case HARD -> new TuningGoal(null, null);
        };
    }

    /** True for Hard: no band, just win as much as possible. */
    public boolean maximise() {
        return peopleMin == null;
    }

    public boolean onTarget(double peopleBbPer100) {
        return !maximise() && peopleBbPer100 >= peopleMin && peopleBbPer100 <= peopleMax;
    }

    /**
     * How much more the bots should win per 100 hands (negative: less) to bring people's win rate
     * to the middle of the band, at most {@code cap} either way.
     */
    public double wantedBotGain(double peopleBbPer100, double cap) {
        double middle = (peopleMin + peopleMax) / 2;
        return Math.max(-cap, Math.min(cap, peopleBbPer100 - middle));
    }

    /** "people win 10 to 30 bb/100", "people about even", "win as much as it can". */
    public String describe() {
        if (maximise()) {
            return "win as much as it can";
        }
        return "people win %s to %s bb/100".formatted(fmt(peopleMin), fmt(peopleMax));
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
