package com.poker.holdem.coach;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Works out the Coach page from hand facts: no database, no Spring, so tests can feed it hands.
 */
public final class CoachReport {

    /** Hands needed before the page says much. */
    public static final int MIN_HANDS = 30;
    /** Most leaks shown. */
    static final int MAX_LEAKS = 3;
    static final int MAX_EXAMPLES = 3;
    private static final double MAX_SEVERITY = 3;
    static final int TREND_WEEKS = 12;

    /** Hands played (VPIP) by position: the range most winning players sit in. */
    static final Map<Position, double[]> SEAT_RANGES = new EnumMap<>(Map.of(
            Position.EARLY, new double[] {12, 18},
            Position.MIDDLE, new double[] {16, 24},
            Position.LATE, new double[] {28, 45},
            Position.BLINDS, new double[] {20, 35}));
    static final int SEAT_MIN_SAMPLE = 20;

    private CoachReport() {
    }

    /** Counts over a set of hands. */
    record Totals(int hands, int played, int raised, int couldReraise, int reraised, int bets, int calls,
                  int couldCbet, int cbet, int facedCbet, int foldedToCbet, int sawFlop, int showdowns,
                  int wonShowdowns, double bigBlindsWon) {

        static Totals of(List<HandFacts> facts) {
            int played = 0, raised = 0, couldReraise = 0, reraised = 0, bets = 0, calls = 0, couldCbet = 0;
            int cbet = 0, facedCbet = 0, foldedToCbet = 0, sawFlop = 0, showdowns = 0, wonShowdowns = 0;
            double bb = 0;
            for (HandFacts f : facts) {
                played += f.played() ? 1 : 0;
                raised += f.raisedPreflop() ? 1 : 0;
                couldReraise += f.couldReraise() ? 1 : 0;
                reraised += f.reraised() ? 1 : 0;
                bets += f.betsAfterFlop();
                calls += f.callsAfterFlop();
                couldCbet += f.couldCbet() ? 1 : 0;
                cbet += f.cbet() ? 1 : 0;
                facedCbet += f.facedCbet() ? 1 : 0;
                foldedToCbet += f.foldedToCbet() ? 1 : 0;
                sawFlop += f.sawFlop() ? 1 : 0;
                showdowns += f.showdown() ? 1 : 0;
                wonShowdowns += f.wonShowdown() ? 1 : 0;
                bb += (double) f.hand().net() / Math.max(1, f.hand().bigBlind());
            }
            return new Totals(facts.size(), played, raised, couldReraise, reraised, bets, calls, couldCbet, cbet,
                    facedCbet, foldedToCbet, sawFlop, showdowns, wonShowdowns, bb);
        }

        CoachNumberResponse number(Metric m) {
            return switch (m) {
                case VPIP -> rate(m, played, hands);
                case PFR -> rate(m, raised, hands);
                case THREE_BET -> rate(m, reraised, couldReraise);
                case AGGRESSION -> {
                    int sample = bets + calls;
                    Double value = sample == 0 ? null : calls == 0 ? (double) bets : round((double) bets / calls, 10);
                    yield new CoachNumberResponse(m.name(), value, sample, sample >= m.minSample, m.low, m.high);
                }
                case CBET -> rate(m, cbet, couldCbet);
                case FOLD_TO_CBET -> rate(m, foldedToCbet, facedCbet);
                case WTSD -> rate(m, showdowns, sawFlop);
                case WSD -> rate(m, wonShowdowns, showdowns);
            };
        }

        List<CoachNumberResponse> numbers() {
            List<CoachNumberResponse> list = new ArrayList<>();
            for (Metric m : Metric.values()) {
                list.add(number(m));
            }
            return list;
        }

        Double bb100() {
            return hands == 0 ? null : round(bigBlindsWon * 100 / hands, 10);
        }
    }

    private static CoachNumberResponse rate(Metric m, int did, int could) {
        return new CoachNumberResponse(m.name(), could == 0 ? null : round(100.0 * did / could, 10), could,
                could >= m.minSample, m.low, m.high);
    }

    private static double round(double v, int per) {
        return Math.round(v * per) / (double) per;
    }

    /**
     * The page.
     *
     * @param facts    the chosen hands (source and period)
     * @param real     real hands in the period
     * @param practice practice hands in the period
     * @param trend    the chosen source's hands of the last 12 weeks
     */
    public static CoachReportResponse build(String source, String period, List<HandFacts> facts, List<HandFacts> real,
                                      List<HandFacts> practice, List<HandFacts> trend, Instant now) {
        Totals totals = Totals.of(facts);
        List<CoachNumberResponse> numbers = totals.numbers();
        Map<Metric, CoachNumberResponse> byMetric = new EnumMap<>(Metric.class);
        for (CoachNumberResponse n : numbers) {
            byMetric.put(Metric.valueOf(n.key()), n);
        }
        List<CoachNumberResponse> seats = seats(facts);
        boolean enough = facts.size() >= MIN_HANDS;
        List<CoachLeakResponse> leaks = enough ? leaks(facts, byMetric, seats) : List.of();
        List<String> strengths = enough ? strengths(numbers) : List.of();
        Totals realTotals = Totals.of(real);
        Totals practiceTotals = Totals.of(practice);
        return new CoachReportResponse(source, period, facts.size(), MIN_HANDS, enough ? style(byMetric) : null,
                totals.bb100(), numbers, seats, leaks, strengths,
                new CoachReportResponse.CoachCompareResponse(
                        new CoachSideResponse(realTotals.hands(), realTotals.bb100(), realTotals.numbers()),
                        new CoachSideResponse(practiceTotals.hands(), practiceTotals.bb100(),
                                practiceTotals.numbers())),
                trend(trend, now));
    }

    static List<CoachNumberResponse> seats(List<HandFacts> facts) {
        List<CoachNumberResponse> list = new ArrayList<>();
        for (Position p : Position.values()) {
            int hands = 0;
            int played = 0;
            for (HandFacts f : facts) {
                if (f.position() == p) {
                    hands++;
                    played += f.played() ? 1 : 0;
                }
            }
            double[] range = SEAT_RANGES.get(p);
            list.add(new CoachNumberResponse(p.name(), hands == 0 ? null : round(100.0 * played / hands, 10), hands,
                    hands >= SEAT_MIN_SAMPLE, range[0], range[1]));
        }
        return list;
    }

    /** TIGHT/LOOSE by hands played, AGGRESSIVE/PASSIVE by how many of them are raised. */
    static String style(Map<Metric, CoachNumberResponse> n) {
        Double vpip = n.get(Metric.VPIP).value();
        Double pfr = n.get(Metric.PFR).value();
        if (vpip == null || pfr == null) {
            return null;
        }
        boolean loose = vpip > Metric.VPIP.high;
        boolean aggressive = vpip == 0 || pfr / vpip >= 0.55;
        return (loose ? "LOOSE_" : "TIGHT_") + (aggressive ? "AGGRESSIVE" : "PASSIVE");
    }

    /** Metrics with enough chances that sit in the winning range, closest to its middle first. */
    static List<String> strengths(List<CoachNumberResponse> numbers) {
        return numbers.stream()
                .filter(n -> n.enough() && n.value() != null && n.value() >= n.low() && n.value() <= n.high())
                .sorted(Comparator.comparingDouble(n -> Math.abs(n.value() - (n.low() + n.high()) / 2)
                        / (n.high() - n.low())))
                .map(CoachNumberResponse::key)
                .toList();
    }

    private record Found(String code, double severity, List<CoachNumberResponse> numbers,
                         Predicate<HandFacts> example) {}

    /** How far outside the range a number is, in range widths (0 inside). */
    private static double off(CoachNumberResponse n) {
        if (n.value() == null) {
            return 0;
        }
        double width = n.high() - n.low();
        if (n.value() > n.high()) {
            return (n.value() - n.high()) / width;
        }
        if (n.value() < n.low()) {
            return (n.low() - n.value()) / width;
        }
        return 0;
    }

    private static boolean above(CoachNumberResponse n) {
        return n.enough() && n.value() != null && n.value() > n.high();
    }

    private static boolean below(CoachNumberResponse n) {
        return n.enough() && n.value() != null && n.value() < n.low();
    }

    static List<CoachLeakResponse> leaks(List<HandFacts> facts, Map<Metric, CoachNumberResponse> n,
                                        List<CoachNumberResponse> seats) {
        List<Found> found = new ArrayList<>();
        CoachNumberResponse vpip = n.get(Metric.VPIP);
        CoachNumberResponse pfr = n.get(Metric.PFR);
        if (vpip.enough() && vpip.value() != null && pfr.value() != null && vpip.value() >= 10
                && pfr.value() < vpip.value() * 0.55 && vpip.value() - pfr.value() >= 8) {
            // Calls far more than raises: how much of the gap, against a "two of three raised" aim.
            double severity = (vpip.value() * 0.67 - pfr.value()) / 10;
            found.add(new Found("CALLS_MORE_THAN_RAISES", severity, List.of(vpip, pfr),
                    f -> f.played() && !f.raisedPreflop()));
        }
        CoachNumberResponse early = seats.stream().filter(s -> s.key().equals(Position.EARLY.name())).findFirst()
                .orElseThrow();
        if (above(early)) {
            found.add(new Found("TOO_MANY_HANDS_EARLY", off(early), List.of(early),
                    f -> f.position() == Position.EARLY && f.played()));
        } else if (above(vpip)) {
            found.add(new Found("TOO_MANY_HANDS", off(vpip), List.of(vpip),
                    f -> f.played() && f.position() != Position.LATE));
        }
        if (below(vpip)) {
            found.add(new Found("TOO_FEW_HANDS", off(vpip), List.of(vpip),
                    f -> !f.played() && f.position() == Position.LATE));
        }
        CoachNumberResponse threeBet = n.get(Metric.THREE_BET);
        if (below(threeBet)) {
            found.add(new Found("RARELY_RERAISES", off(threeBet) * 0.8, List.of(threeBet),
                    f -> f.couldReraise() && !f.reraised() && f.played()));
        }
        CoachNumberResponse af = n.get(Metric.AGGRESSION);
        if (af.enough() && af.value() != null && af.value() < 1.5) {
            found.add(new Found("PASSIVE_AFTER_FLOP", (1.5 - af.value()) / 0.75 + 0.5, List.of(af),
                    f -> f.callsAfterFlop() > 0 && f.betsAfterFlop() == 0));
        }
        CoachNumberResponse cbet = n.get(Metric.CBET);
        if (below(cbet)) {
            found.add(new Found("RARELY_CBETS", off(cbet), List.of(cbet), f -> f.couldCbet() && !f.cbet()));
        }
        CoachNumberResponse foldToCbet = n.get(Metric.FOLD_TO_CBET);
        if (above(foldToCbet)) {
            found.add(new Found("GIVES_UP_ON_FLOP", off(foldToCbet), List.of(foldToCbet), HandFacts::foldedToCbet));
        }
        CoachNumberResponse wtsd = n.get(Metric.WTSD);
        CoachNumberResponse wsd = n.get(Metric.WSD);
        if (above(wtsd) && wsd.value() != null && wsd.value() < Metric.WSD.low) {
            found.add(new Found("CALLS_DOWN_TOO_OFTEN", off(wtsd) + off(wsd), List.of(wtsd, wsd),
                    f -> f.showdown() && !f.wonShowdown()));
        }
        // Capped, so one far-off number doesn't always win; ties keep the order above (preflop first).
        return found.stream()
                .sorted(Comparator.comparingDouble((Found f) -> Math.min(MAX_SEVERITY, f.severity())).reversed())
                .limit(MAX_LEAKS)
                .map(l -> new CoachLeakResponse(l.code(), l.numbers(), examples(facts, l.example())))
                .toList();
    }

    /** Recent hands where it happened, the ones that cost chips first. */
    static List<CoachExampleResponse> examples(List<HandFacts> facts, Predicate<HandFacts> where) {
        List<HandFacts> matching = facts.stream().filter(where).toList();
        List<HandFacts> picked = new ArrayList<>(matching.stream().filter(f -> f.hand().net() < 0)
                .limit(MAX_EXAMPLES).toList());
        for (HandFacts f : matching) {
            if (picked.size() >= MAX_EXAMPLES) {
                break;
            }
            if (!picked.contains(f)) {
                picked.add(f);
            }
        }
        return picked.stream()
                .sorted(Comparator.comparing((HandFacts f) -> f.hand().playedAt()).reversed())
                .map(f -> new CoachExampleResponse(f.hand().id(), f.hand().practice(), f.hand().playedAt(),
                        f.hand().cards(), f.position(), f.foldedOn(), f.showdown(), f.hand().net()))
                .toList();
    }

    /** The last 12 weeks (Monday to Sunday, UTC), oldest first, the current week last. */
    static List<CoachWeekResponse> trend(List<HandFacts> facts, Instant now) {
        LocalDate thisWeek = now.atZone(ZoneOffset.UTC).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<CoachWeekResponse> weeks = new ArrayList<>();
        for (int i = TREND_WEEKS - 1; i >= 0; i--) {
            LocalDate start = thisWeek.minusWeeks(i);
            Instant from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant to = start.plusWeeks(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            List<HandFacts> week = facts.stream()
                    .filter(f -> !f.hand().playedAt().isBefore(from) && f.hand().playedAt().isBefore(to))
                    .toList();
            Totals t = Totals.of(week);
            weeks.add(new CoachWeekResponse(start, t.hands(), t.number(Metric.VPIP).value(),
                    t.number(Metric.PFR).value(), t.bb100()));
        }
        return weeks;
    }
}
