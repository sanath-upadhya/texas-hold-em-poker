package com.poker.holdem.analytics;

import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Site-wide numbers for staff (SecurityConfig: {@code /api/analytics/**} needs Analytics or Admin). */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analytics;

    public AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    /**
     * Sign-ups, active players and hands played for the last {@code days} days (7, 30 or 90;
     * default 30), with days cut in {@code tz} (an IANA zone such as {@code Europe/London}; default
     * UTC). Updated at most every 5 minutes.
     */
    @GetMapping("/summary")
    public AnalyticsSummaryResponse summary(@RequestParam(defaultValue = "30") int days,
                                            @RequestParam(defaultValue = "UTC") String tz) {
        AnalyticsRange range = AnalyticsRange.ofDays(days);
        if (range == null) {
            throw new InvalidFieldException("days", "Days must be 7, 30 or 90");
        }
        return analytics.summary(range, zone(tz));
    }

    /**
     * A named zone only: Postgres reads a bare offset like {@code +05:30} the other way round
     * (POSIX), so offsets other than UTC are refused.
     */
    private static ZoneId zone(String tz) {
        try {
            ZoneId zone = ZoneId.of(tz);
            if (zone instanceof ZoneOffset offset) {
                if (offset.getTotalSeconds() != 0) {
                    throw new InvalidFieldException("tz", "Use a named time zone such as Europe/London");
                }
                return ZoneId.of("UTC");
            }
            return zone;
        } catch (DateTimeException e) {
            throw new InvalidFieldException("tz", "Unknown time zone");
        }
    }
}
