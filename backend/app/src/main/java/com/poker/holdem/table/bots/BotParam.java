package com.poker.holdem.table.bots;

/**
 * A number a bot decides with, such as how strong a hand must be to open or how often it bluffs.
 * Each has a safe range that tuning never leaves. {@link #family} says which bots read it: the
 * Easy bot ({@link com.poker.holdem.table.SimpleBotPolicy}) or the Medium and Hard ones
 * ({@link SmartBotPolicy}). Default values per difficulty are in {@link BotParams}.
 *
 * <p>The style (0 cautious .. 100 aggressive) still shifts these per bot; these are the values for
 * a balanced bot. {@link #description} is the plain words the admin console shows for a change.
 */
public enum BotParam {

    // Easy: chances are in percent, as the Easy bot rolls whole numbers.
    EASY_RAISE_STRONG(Family.SIMPLE, "Raises a strong hand (% of the time)", 20, 80),
    EASY_RAISE_VERY_STRONG(Family.SIMPLE, "Raises a very strong hand (% of the time)", 50, 95),
    EASY_BLUFF(Family.SIMPLE, "Bets with nothing when aggressive (% at the most aggressive style)", 0, 50),
    EASY_FOLD_MIDDLING(Family.SIMPLE, "Folds a middling hand to a big bet when cautious (% at the most cautious style)",
            20, 90),
    EASY_LOOSE_CALL(Family.SIMPLE, "Calls a cheap bet with a weak hand (% of the time)", 10, 70),

    // Medium and Hard: equities and shares are fractions (0.1 = 10%).
    OPEN_AT(Family.SMART, "How strong a hand must be to open (1 = an average hand)", 0.75, 1.25),
    OPEN_PER_OPPONENT(Family.SMART, "How much stronger it opens for each extra player", 0.05, 0.2),
    OPEN_SIZE(Family.SMART, "Opening raise size (times the big blind)", 2.0, 4.0),
    LIMP_GAP(Family.SMART, "How much weaker than an opening hand it still limps with (Medium)", 0.05, 0.35),
    RERAISE_AT(Family.SMART, "How strong a hand must be to re-raise before the flop", 1.1, 1.8),
    RERAISE_PER_OPPONENT(Family.SMART, "How much stronger it re-raises for each extra player", 0.05, 0.3),
    PREFLOP_CALL_MARGIN(Family.SMART, "Extra equity it wants to call a raise before the flop", -0.05, 0.1),
    PREFLOP_CALL_FLOOR(Family.SMART, "Weakest hand it calls a raise with before the flop", 0.7, 1.1),
    VALUE_BET_AT(Family.SMART, "How strong a hand must be to bet for value after the flop", -0.15, 0.2),
    MONSTER_AT(Family.SMART, "How strong a hand must be to bet big", 0.4, 0.8),
    TRAP_RATE(Family.SMART, "Checks a very strong hand to trap (Hard)", 0.0, 0.3),
    BLUFF_RATE(Family.SMART, "Bluffs when checked to, heads-up", 0.02, 0.25),
    BLUFF_MULTIWAY(Family.SMART, "Share of that bluffing it keeps against several players", 0.1, 0.7),
    CBET_HEADS_UP(Family.SMART, "Extra bets on the flop after raising before it, heads-up (Hard)", 0.0, 0.5),
    CBET_MULTIWAY(Family.SMART, "Extra bets on the flop after raising before it, several players (Hard)", 0.0, 0.3),
    SEMI_BLUFF(Family.SMART, "Extra bets with a draw (Hard)", 0.0, 0.3),
    BET_SIZE_VALUE(Family.SMART, "Value bet size (share of the pot)", 0.33, 1.0),
    BET_SIZE_BIG(Family.SMART, "Big bet size with a very strong hand (share of the pot)", 0.5, 1.2),
    BET_SIZE_BLUFF(Family.SMART, "Bluff size (share of the pot)", 0.33, 1.0),
    RAISE_AT(Family.SMART, "How strong a hand must be to raise a bet after the flop", 0.3, 0.7),
    DRAW_RAISE_RATE(Family.SMART, "Raises a bet with a draw, heads-up (Hard)", 0.0, 0.2),
    CALL_MARGIN(Family.SMART, "Equity it gives up to call a bet after the flop", -0.05, 0.1),
    CALL_SLACK(Family.SMART, "How much short of the price it still calls (hates folding)", 0.0, 0.12);

    /** Which bots read a number. */
    public enum Family { SIMPLE, SMART }

    private final Family family;
    private final String description;
    private final double min;
    private final double max;

    BotParam(Family family, String description, double min, double max) {
        this.family = family;
        this.description = description;
        this.min = min;
        this.max = max;
    }

    public Family family() {
        return family;
    }

    public String description() {
        return description;
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    /** The value moved into the safe range. */
    public double clamp(double value) {
        return Math.max(min, Math.min(max, value));
    }
}
