package com.poker.holdem.coach;

import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * The Coach page for a player: loads their hands ({@link CoachHands}), works out the page
 * ({@link CoachReport}) and keeps it for a minute per player, source and period.
 */
@Service
public class CoachService {

    static final Duration CACHE_FOR = Duration.ofMinutes(1);
    private static final int MAX_CACHED = 2000;

    enum Source { REAL, PRACTICE, BOTH }

    private record Key(UUID user, Source source, String period) {}

    private record Cached(Instant at, CoachReportResponse page) {}

    private final CoachHands hands;
    private final Clock clock;
    private final Map<Key, Cached> cache = new ConcurrentHashMap<>();

    public CoachService(CoachHands hands, Clock clock) {
        this.hands = hands;
        this.clock = clock;
    }

    /**
     * @param source real, practice or both (any case)
     * @param period 30, 90 or all
     */
    public CoachReportResponse page(UUID userId, String source, String period) {
        Source s = parseSource(source);
        String p = parsePeriod(period);
        Instant now = clock.instant();
        Key key = new Key(userId, s, p);
        Cached cached = cache.get(key);
        if (cached != null && cached.at().plus(CACHE_FOR).isAfter(now)) {
            return cached.page();
        }
        CoachReportResponse page = build(userId, s, p, now);
        if (cache.size() >= MAX_CACHED) {
            cache.entrySet().removeIf(e -> !e.getValue().at().plus(CACHE_FOR).isAfter(now));
            if (cache.size() >= MAX_CACHED) {
                cache.clear();
            }
        }
        cache.put(key, new Cached(now, page));
        return page;
    }

    private CoachReportResponse build(UUID userId, Source source, String period, Instant now) {
        Instant periodStart = "ALL".equals(period) ? Instant.EPOCH : now.minus(Duration.ofDays(Long.parseLong(period)));
        Instant trendStart = now.atZone(ZoneOffset.UTC).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .minusWeeks(CoachReport.TREND_WEEKS - 1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant loadFrom = periodStart.isBefore(trendStart) ? periodStart : trendStart;

        List<HandFacts> real = HandFacts.of(hands.real(userId, loadFrom));
        List<HandFacts> practice = HandFacts.of(hands.practice(userId, loadFrom));
        List<HandFacts> realInPeriod = since(real, periodStart);
        List<HandFacts> practiceInPeriod = since(practice, periodStart);
        List<HandFacts> chosen = switch (source) {
            case REAL -> realInPeriod;
            case PRACTICE -> practiceInPeriod;
            case BOTH -> merge(realInPeriod, practiceInPeriod);
        };
        List<HandFacts> trend = since(switch (source) {
            case REAL -> real;
            case PRACTICE -> practice;
            case BOTH -> merge(real, practice);
        }, trendStart);
        return CoachReport.build(source.name(), period, chosen, realInPeriod, practiceInPeriod, trend, now);
    }

    private static List<HandFacts> since(List<HandFacts> facts, Instant from) {
        return facts.stream().filter(f -> !f.hand().playedAt().isBefore(from)).toList();
    }

    /** Both lists, newest first. */
    private static List<HandFacts> merge(List<HandFacts> a, List<HandFacts> b) {
        List<HandFacts> all = new ArrayList<>(a.size() + b.size());
        all.addAll(a);
        all.addAll(b);
        all.sort((x, y) -> y.hand().playedAt().compareTo(x.hand().playedAt()));
        return all;
    }

    private static Source parseSource(String source) {
        try {
            return Source.valueOf(source.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidFieldException("source", "Pick real, practice or both");
        }
    }

    private static String parsePeriod(String period) {
        String p = period.toUpperCase(Locale.ROOT);
        if (!p.equals("30") && !p.equals("90") && !p.equals("ALL")) {
            throw new InvalidFieldException("period", "Pick 30, 90 or all");
        }
        return p;
    }
}
