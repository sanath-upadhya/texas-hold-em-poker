package com.poker.holdem.table.bots.tuning;

import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.bots.BotMatch;
import com.poker.holdem.table.bots.BotParam;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.PersonPolicy;
import com.poker.holdem.table.bots.PlayerProfile;
import com.poker.holdem.table.bots.SanityWatch;
import com.poker.holdem.table.practice.BotDifficulty;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * One night's tuning of one difficulty, without Spring or a database: given how the bots did
 * against people and how people play, it tries settings near today's and keeps the best only if
 * it clearly helps and passes every guardrail.
 *
 * <ol>
 *   <li>Too few hands against people: skipped. Easy and Medium already on target: no change.
 *   <li>A few {@code candidates}, each moving one to three numbers by at most {@code maxStep}
 *       (10%) of their value, and never out of their safe range.
 *   <li>Each plays duplicate matches against a {@link PersonPolicy} built from the measured
 *       {@link PlayerProfile}, on the same cards as today's settings.
 *   <li>The best is played again on fresh cards (it must hold up) through a {@link SanityWatch}
 *       (no folding when checking is free, no folding a monster on the river).
 *   <li>The order must hold: Hard still clearly beats Medium, Medium still beats Easy.
 * </ol>
 */
public final class BotTuner {

    /** Numbers only Hard uses: Medium never reads them, so tuning them for Medium is pointless. */
    static final Set<BotParam> HARD_ONLY = EnumSet.of(BotParam.TRAP_RATE, BotParam.CBET_HEADS_UP,
            BotParam.CBET_MULTIWAY, BotParam.SEMI_BLUFF, BotParam.DRAW_RAISE_RATE);
    /** Numbers only Medium uses. */
    static final Set<BotParam> MEDIUM_ONLY = EnumSet.of(BotParam.LIMP_GAP);
    /** How clearly the stronger difficulty must win heads-up, in bb/100. */
    static final double ORDER_MARGIN = 5;
    /** The most a night aims to move Easy or Medium, in bb/100. */
    static final double MAX_WANTED_GAIN = 15;

    /**
     * @param minHands fewest hands against people (where every bot was this difficulty) to tune at all
     * @param candidates settings tried each night
     * @param testDeals deals per candidate (each played twice, heads-up)
     * @param confirmDeals deals for the fresh-cards check of the best one
     * @param orderDeals deals for each Hard > Medium > Easy check
     * @param maxStep largest move of a number in one night, as a share of its value
     * @param minGain how much the best must beat today's on fresh cards (bb/100) to be kept
     */
    public record Settings(int minHands, int candidates, int testDeals, int confirmDeals, int orderDeals,
                           double maxStep, double minGain) {}

    /**
     * What tuning knows tonight.
     *
     * @param current every difficulty's settings in use now (tuned or Rules)
     * @param hands hands against people this week where every bot was this difficulty
     * @param peopleBbPer100 people's win rate in those hands, null if none
     */
    public record Input(BotDifficulty difficulty, Map<BotDifficulty, BotParams> current, int hands,
                        Double peopleBbPer100, PlayerProfile profile, long seed) {}

    public enum Outcome { CHANGED, NO_CHANGE, SKIPPED }

    public record Change(BotParam param, double from, double to) {}

    /**
     * {@code params} is set only when {@code outcome} is CHANGED (with the version still that of
     * today's settings); {@code detail} says in plain words what happened.
     */
    public record Result(Outcome outcome, BotParams params, List<Change> changes, String detail, String testResult) {

        static Result skipped(String detail) {
            return new Result(Outcome.SKIPPED, null, List.of(), detail, null);
        }

        static Result noChange(String detail) {
            return new Result(Outcome.NO_CHANGE, null, List.of(), detail, null);
        }
    }

    private record Scored(BotParams params, double gain) {}

    private final Settings settings;
    private final ExecutorService pool;

    public BotTuner(Settings settings, ExecutorService pool) {
        this.settings = settings;
        this.pool = pool;
    }

    public Result tune(Input in) {
        BotDifficulty d = in.difficulty();
        TuningGoal goal = TuningGoal.of(d);
        BotParams current = in.current().get(d);
        if (in.hands() < settings.minHands()) {
            return Result.skipped("Not enough hands against people: %,d of %,d".formatted(in.hands(),
                    settings.minHands()));
        }
        Double wanted = null;
        if (!goal.maximise()) {
            double people = in.peopleBbPer100() == null ? 0 : in.peopleBbPer100();
            if (goal.onTarget(people)) {
                return Result.noChange("On target: people win %s bb/100".formatted(signed(people)));
            }
            wanted = goal.wantedBotGain(people, MAX_WANTED_GAIN);
        }

        Random random = new Random(in.seed());
        long testSeed = random.nextLong();
        double baseline = vsPerson(d, current, in.profile(), settings.testDeals(), testSeed, null);
        List<BotParams> candidates = new ArrayList<>();
        for (int i = 0; i < settings.candidates(); i++) {
            candidates.add(mutate(d, current, random));
        }
        List<Future<Scored>> futures = new ArrayList<>();
        for (BotParams candidate : candidates) {
            futures.add(pool.submit(() -> new Scored(candidate,
                    vsPerson(d, candidate, in.profile(), settings.testDeals(), testSeed, null) - baseline)));
        }
        Scored best = null;
        for (Future<Scored> f : futures) {
            Scored s = join(f);
            if (best == null || score(s.gain(), wanted) > score(best.gain(), wanted)) {
                best = s;
            }
        }
        String tested = "%,d candidates".formatted(candidates.size());
        if (best == null || !improves(best.gain(), wanted)) {
            return Result.noChange("No change: none of the %s beat v%d in testing".formatted(tested,
                    current.version()));
        }

        // Fresh cards, watched for silly moves.
        long confirmSeed = random.nextLong();
        double confirmBase = vsPerson(d, current, in.profile(), settings.confirmDeals(), confirmSeed, null);
        SanityWatch watch = new SanityWatch(policy(d, best.params()));
        double confirmGain = vsPerson(d, best.params(), in.profile(), settings.confirmDeals(), confirmSeed, watch)
                - confirmBase;
        int testHands = settings.confirmDeals() * 2;
        if (!watch.mistakes().isEmpty()) {
            return Result.noChange("Rejected: the best candidate " + watch.mistakes().getFirst());
        }
        if (!holdsUp(confirmGain, wanted)) {
            return Result.noChange("No change: the best candidate didn't hold up on fresh cards (%s bb/100)"
                    .formatted(signed(confirmGain)));
        }
        String order = orderProblem(d, best.params(), in.current(), random.nextLong());
        if (order != null) {
            return Result.noChange("Rejected: " + order);
        }

        List<Change> changes = new ArrayList<>();
        for (BotParam p : BotParam.values()) {
            if (current.has(p) && current.get(p) != best.params().get(p)) {
                changes.add(new Change(p, current.get(p), best.params().get(p)));
            }
        }
        String testResult = goal.maximise()
                ? "Beat v%d by %s bb/100 in %,d test hands".formatted(current.version(), signed(confirmGain), testHands)
                : "Bots %s bb/100 against v%d in %,d test hands, toward %s".formatted(signed(confirmGain),
                        current.version(), testHands, goal.describe());
        return new Result(Outcome.CHANGED, best.params(), changes,
                "Changed %d number%s".formatted(changes.size(), changes.size() == 1 ? "" : "s"), testResult);
    }

    private static double score(double gain, Double wanted) {
        return wanted == null ? gain : -Math.abs(gain - wanted);
    }

    /** Whether a candidate's test gain moves the right way enough to try it on fresh cards. */
    private boolean improves(double gain, Double wanted) {
        if (wanted == null) {
            return gain > settings.minGain();
        }
        return Math.signum(gain) == Math.signum(wanted) && Math.abs(gain - wanted) < Math.abs(wanted) - 0.5;
    }

    private boolean holdsUp(double gain, Double wanted) {
        if (wanted == null) {
            return gain >= settings.minGain();
        }
        return Math.signum(gain) == Math.signum(wanted) && Math.abs(gain) >= 0.5;
    }

    /** One to three numbers this difficulty reads, each moved up or down by at most {@code maxStep}. */
    BotParams mutate(BotDifficulty d, BotParams current, Random random) {
        List<BotParam> tunable = tunable(d, current);
        BotParams next = current;
        int moves = 1 + random.nextInt(Math.min(3, tunable.size()));
        for (int i = 0; i < moves; i++) {
            BotParam p = tunable.get(random.nextInt(tunable.size()));
            double value = current.get(p);
            // Up or down at random, but away from a bound it already sits on.
            int direction = value <= p.min() ? 1 : value >= p.max() ? -1 : random.nextBoolean() ? 1 : -1;
            next = next.with(p, value + direction * maxMove(p, value) * (0.3 + 0.7 * random.nextDouble()));
        }
        return next;
    }

    /** The most a number may move in one night: {@code maxStep} of its value (of a tenth of its range near 0). */
    double maxMove(BotParam p, double value) {
        return settings.maxStep() * Math.max(Math.abs(value), 0.1 * (p.max() - p.min()));
    }

    static List<BotParam> tunable(BotDifficulty d, BotParams params) {
        List<BotParam> list = new ArrayList<>();
        for (BotParam p : BotParam.values()) {
            if (!params.has(p) || d == BotDifficulty.MEDIUM && HARD_ONLY.contains(p)
                    || d == BotDifficulty.HARD && MEDIUM_ONLY.contains(p)) {
                continue;
            }
            list.add(p);
        }
        return list;
    }

    /** Null if Hard > Medium > Easy still holds with the candidate, else what broke. */
    private String orderProblem(BotDifficulty d, BotParams candidate, Map<BotDifficulty, BotParams> current,
                                long seed) {
        BotDifficulty[] order = {BotDifficulty.EASY, BotDifficulty.MEDIUM, BotDifficulty.HARD};
        int at = d.ordinal();
        if (at > 0 && !clearlyBeats(order[at], candidate, order[at - 1], current.get(order[at - 1]), seed)) {
            return "%s no longer clearly beats %s".formatted(order[at].displayName(), order[at - 1].displayName());
        }
        if (at < 2 && !clearlyBeats(order[at + 1], current.get(order[at + 1]), order[at], candidate, seed + 1)) {
            return "%s would now play about as well as %s".formatted(order[at].displayName(),
                    order[at + 1].displayName());
        }
        return null;
    }

    private boolean clearlyBeats(BotDifficulty strong, BotParams strongParams, BotDifficulty weak,
                                 BotParams weakParams, long seed) {
        BotMatch.Result r = BotMatch.play(List.of(policy(strong, strongParams), policy(weak, weakParams)),
                settings.orderDeals(), seed);
        return r.bbPer100()[0] > ORDER_MARGIN;
    }

    /** The bot's win rate against a typical person, heads-up, bb/100. */
    private static double vsPerson(BotDifficulty d, BotParams params, PlayerProfile profile, int deals, long seed,
                                   SanityWatch watch) {
        BotPolicy bot = watch != null ? watch : policy(d, params);
        return BotMatch.play(List.of(bot, new PersonPolicy(profile)), deals, seed).bbPer100()[0];
    }

    private static BotPolicy policy(BotDifficulty d, BotParams params) {
        return d.policy(50, () -> params);
    }

    static String signed(double v) {
        return (v >= 0 ? "+" : "−") + String.format(Locale.ROOT, "%.1f", Math.abs(v));
    }

    private static <T> T join(Future<T> f) {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Tuning interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Tuning match failed", e.getCause());
        }
    }
}
