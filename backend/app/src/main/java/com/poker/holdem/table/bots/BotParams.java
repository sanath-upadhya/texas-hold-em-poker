package com.poker.holdem.table.bots;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The numbers one difficulty of bot decides with ({@link BotParam}), and which version they are:
 * 0 is the Rules numbers the bots shipped with ({@link #easy()}, {@link #medium()},
 * {@link #hard()}); tuning makes later versions. Immutable.
 */
public final class BotParams {

    /** The version of the shipped Rules numbers. */
    public static final int RULES_VERSION = 0;

    private static final BotParams EASY = rules(Map.of(
            BotParam.EASY_RAISE_STRONG, 50.0,
            BotParam.EASY_RAISE_VERY_STRONG, 80.0,
            BotParam.EASY_BLUFF, 25.0,
            BotParam.EASY_FOLD_MIDDLING, 60.0,
            BotParam.EASY_LOOSE_CALL, 40.0));

    private static final BotParams MEDIUM = rules(smart(0.04, 0.66, 0.66, 0.66, 0.06));
    private static final BotParams HARD = rules(smart(-0.04, 0.6, 0.75, 0.5, 0.0));

    private final int version;
    private final Map<BotParam, Double> values;

    private BotParams(int version, Map<BotParam, Double> values) {
        this.version = version;
        this.values = values;
    }

    /** The Easy bot's Rules numbers. */
    public static BotParams easy() {
        return EASY;
    }

    /** The Medium bot's Rules numbers. */
    public static BotParams medium() {
        return MEDIUM;
    }

    /** The Hard bot's Rules numbers. */
    public static BotParams hard() {
        return HARD;
    }

    private static Map<BotParam, Double> smart(double valueBetAt, double valueSize, double bigSize, double bluffSize,
                                               double callSlack) {
        Map<BotParam, Double> v = new EnumMap<>(BotParam.class);
        v.put(BotParam.OPEN_AT, 0.95);
        v.put(BotParam.OPEN_PER_OPPONENT, 0.11);
        v.put(BotParam.OPEN_SIZE, 3.0);
        v.put(BotParam.LIMP_GAP, 0.2);
        v.put(BotParam.RERAISE_AT, 1.35);
        v.put(BotParam.RERAISE_PER_OPPONENT, 0.15);
        v.put(BotParam.PREFLOP_CALL_MARGIN, 0.03);
        v.put(BotParam.PREFLOP_CALL_FLOOR, 0.9);
        v.put(BotParam.VALUE_BET_AT, valueBetAt);
        v.put(BotParam.MONSTER_AT, 0.6);
        v.put(BotParam.TRAP_RATE, 0.12);
        v.put(BotParam.BLUFF_RATE, 0.08);
        v.put(BotParam.BLUFF_MULTIWAY, 0.35);
        v.put(BotParam.CBET_HEADS_UP, 0.25);
        v.put(BotParam.CBET_MULTIWAY, 0.1);
        v.put(BotParam.SEMI_BLUFF, 0.15);
        v.put(BotParam.BET_SIZE_VALUE, valueSize);
        v.put(BotParam.BET_SIZE_BIG, bigSize);
        v.put(BotParam.BET_SIZE_BLUFF, bluffSize);
        v.put(BotParam.RAISE_AT, 0.45);
        v.put(BotParam.DRAW_RAISE_RATE, 0.06);
        v.put(BotParam.CALL_MARGIN, 0.02);
        v.put(BotParam.CALL_SLACK, callSlack);
        return v;
    }

    private static BotParams rules(Map<BotParam, Double> values) {
        return new BotParams(RULES_VERSION, new EnumMap<>(values));
    }

    /**
     * Numbers read back from storage: anything missing (a number added since) takes the value in
     * {@code base}, unknown names are ignored, and every value is kept inside its safe range.
     */
    public static BotParams of(int version, Map<String, ? extends Number> stored, BotParams base) {
        Map<BotParam, Double> values = new EnumMap<>(base.values);
        stored.forEach((name, value) -> {
            BotParam param = find(name);
            if (param != null && values.containsKey(param) && value != null) {
                values.put(param, param.clamp(value.doubleValue()));
            }
        });
        return new BotParams(version, values);
    }

    private static BotParam find(String name) {
        try {
            return BotParam.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public int version() {
        return version;
    }

    /** The value of a number these bots use. */
    public double get(BotParam param) {
        Double value = values.get(param);
        if (value == null) {
            throw new IllegalArgumentException(param + " is not one of these bots' numbers");
        }
        return value;
    }

    /** Whether these bots use the number. */
    public boolean has(BotParam param) {
        return values.containsKey(param);
    }

    /** A copy with one number changed (kept inside its safe range). */
    public BotParams with(BotParam param, double value) {
        get(param);
        Map<BotParam, Double> copy = new EnumMap<>(values);
        copy.put(param, param.clamp(value));
        return new BotParams(version, copy);
    }

    /** The same numbers under another version. */
    public BotParams withVersion(int newVersion) {
        return new BotParams(newVersion, values);
    }

    /** The numbers by name, in {@link BotParam} order, for storage. */
    public Map<String, Double> toMap() {
        Map<String, Double> map = new LinkedHashMap<>();
        values.forEach((param, value) -> map.put(param.name(), value));
        return map;
    }

    /** Same numbers, whatever the version. */
    public boolean sameNumbers(BotParams other) {
        return values.equals(other.values);
    }

    @Override
    public String toString() {
        return "BotParams[v" + version + " " + values + "]";
    }
}
