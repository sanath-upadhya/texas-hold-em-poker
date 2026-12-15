package com.poker.holdem.analytics;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Site-wide numbers for the Analytics tab: sign-ups (and those from invites), invite bonuses, deletions, active players and hands played per day, cut
 * in the viewer's time zone. Bots aren't accounts and practice hands aren't saved, so neither
 * counts. Worked out at most once every 5 minutes per range and time zone on each server; who is
 * seated right now is always live.
 */
@Service
public class AnalyticsService {

    static final Duration CACHE_FOR = Duration.ofMinutes(5);
    /** Staff only, but the time zone comes from the request: don't let the cache grow without end. */
    private static final int MAX_CACHED = 64;

    private static final String SIGN_UPS = """
            SELECT (created_at AT TIME ZONE :tz)::date AS day, count(*) AS n
            FROM users WHERE created_at >= :start AND created_at < :end
            GROUP BY day
            """;
    private static final String HANDS = """
            SELECT (ended_at AT TIME ZONE :tz)::date AS day, count(*) AS n
            FROM hands WHERE ended_at >= :start AND ended_at < :end
            GROUP BY day
            """;
    private static final String ACTIVE = """
            SELECT (h.ended_at AT TIME ZONE :tz)::date AS day, count(DISTINCT hp.user_id) AS n
            FROM hands h JOIN hand_players hp ON hp.hand_id = h.id
            WHERE h.ended_at >= :start AND h.ended_at < :end
            GROUP BY day
            """;
    private static final String ACTIVE_IN_RANGE = """
            SELECT count(DISTINCT hp.user_id)
            FROM hands h JOIN hand_players hp ON hp.hand_id = h.id
            WHERE h.ended_at >= :start AND h.ended_at < :end
            """;
    private static final String DELETIONS = """
            SELECT (deleted_at AT TIME ZONE :tz)::date AS day, count(*) AS n
            FROM users WHERE deleted_at >= :start AND deleted_at < :end
            GROUP BY day
            """;
    /** Deletions an admin made: the account has a DELETE row in the activity log. */
    private static final String DELETIONS_BY_ADMIN = """
            SELECT count(*) FROM users u
            WHERE u.deleted_at >= :start AND u.deleted_at < :end
              AND EXISTS (SELECT 1 FROM admin_actions a WHERE a.target_id = u.id AND a.action = 'DELETE')
            """;
    /** Accounts created through an invite (a player's own link or code, or a private table's link). */
    private static final String INVITE_SIGN_UPS = """
            SELECT (r.created_at AT TIME ZONE :tz)::date AS day, count(*) AS n
            FROM referrals r WHERE r.created_at >= :start AND r.created_at < :end
            GROUP BY day
            """;
    /** Invite bonuses decided in the range (paid, not paid) and their chips. */
    private static final String INVITE_BONUSES = """
            SELECT count(*) FILTER (WHERE state = 'PAID') AS paid,
                   coalesce(sum(bonus_chips) FILTER (WHERE state = 'PAID'), 0) AS chips,
                   count(*) FILTER (WHERE state = 'NOT_PAID') AS not_paid
            FROM referrals WHERE decided_at >= :start AND decided_at < :end
            """;
    private static final String INVITES_HELD = "SELECT count(*) FROM referrals WHERE state = 'HELD'";
    private static final String DELETED = "SELECT count(*) FROM users WHERE deleted_at < :end";
    private static final String REGISTERED = "SELECT count(*) FROM users WHERE created_at < :end";
    private static final String SEATED = """
            SELECT count(DISTINCT s.user_id) AS players, count(DISTINCT s.table_id) AS tables
            FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
            WHERE t.status = 'OPEN'
            """;

    private record Key(int days, ZoneId zone) {
    }

    private record Totals(Instant computedAt, LocalDate from, LocalDate to, long registered, long deleted,
                          long signUps, long deletions, long deletionsByAdmin, long activePlayers,
                          long handsPlayed, long inviteSignUps, long invitesPaid, long inviteChipsPaid,
                          long invitesNotPaid, List<AnalyticsDayResponse> daily) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final Map<Key, Totals> cache = new ConcurrentHashMap<>();

    public AnalyticsService(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public AnalyticsSummaryResponse summary(AnalyticsRange range, ZoneId zone) {
        Instant now = clock.instant();
        Totals totals = totals(new Key(range.days(), zone), now);
        Map<String, Object> seated = jdbc.queryForMap(SEATED, Map.of());
        return new AnalyticsSummaryResponse(range.days(), zone.getId(), totals.from(), totals.to(),
                totals.registered(), totals.deleted(), totals.signUps(), totals.deletions(),
                totals.deletionsByAdmin(), totals.activePlayers(), totals.handsPlayed(),
                new AnalyticsInvitesResponse(totals.inviteSignUps(), totals.invitesPaid(), totals.inviteChipsPaid(),
                        totals.invitesNotPaid(), count(INVITES_HELD, new MapSqlParameterSource())),
                ((Number) seated.get("players")).longValue(), ((Number) seated.get("tables")).longValue(),
                totals.computedAt(), totals.daily());
    }

    /** Forgets the cached numbers (for tests). */
    void clearCache() {
        cache.clear();
    }

    private Totals totals(Key key, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, key.zone());
        Totals cached = cache.get(key);
        // A new day means new days on the charts, even if the cached numbers are fresh.
        if (cached != null && cached.computedAt().plus(CACHE_FOR).isAfter(now)
                && !cached.computedAt().isAfter(now) && cached.to().equals(today)) {
            return cached;
        }
        LocalDate from = today.minusDays(key.days() - 1L);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tz", key.zone().getId())
                .addValue("start", Timestamp.from(from.atStartOfDay(key.zone()).toInstant()))
                .addValue("end", Timestamp.from(today.plusDays(1).atStartOfDay(key.zone()).toInstant()));

        Map<LocalDate, Long> signUps = perDay(SIGN_UPS, params);
        Map<LocalDate, Long> hands = perDay(HANDS, params);
        Map<LocalDate, Long> active = perDay(ACTIVE, params);
        Map<LocalDate, Long> deletions = perDay(DELETIONS, params);
        Map<LocalDate, Long> inviteSignUps = perDay(INVITE_SIGN_UPS, params);
        Map<String, Object> bonuses = jdbc.queryForMap(INVITE_BONUSES, params);
        List<AnalyticsDayResponse> daily = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            daily.add(new AnalyticsDayResponse(d, signUps.getOrDefault(d, 0L), active.getOrDefault(d, 0L),
                    hands.getOrDefault(d, 0L), deletions.getOrDefault(d, 0L), inviteSignUps.getOrDefault(d, 0L)));
        }
        Totals totals = new Totals(now, from, today,
                count(REGISTERED, params),
                count(DELETED, params),
                signUps.values().stream().mapToLong(Long::longValue).sum(),
                deletions.values().stream().mapToLong(Long::longValue).sum(),
                count(DELETIONS_BY_ADMIN, params),
                count(ACTIVE_IN_RANGE, params),
                hands.values().stream().mapToLong(Long::longValue).sum(),
                inviteSignUps.values().stream().mapToLong(Long::longValue).sum(),
                ((Number) bonuses.get("paid")).longValue(), ((Number) bonuses.get("chips")).longValue(),
                ((Number) bonuses.get("not_paid")).longValue(),
                List.copyOf(daily));
        if (cache.size() >= MAX_CACHED) {
            cache.clear();
        }
        cache.put(key, totals);
        return totals;
    }

    private Map<LocalDate, Long> perDay(String sql, MapSqlParameterSource params) {
        Map<LocalDate, Long> byDay = new HashMap<>();
        jdbc.query(sql, params, rs -> {
            byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n"));
        });
        return byDay;
    }

    private long count(String sql, MapSqlParameterSource params) {
        Long n = jdbc.queryForObject(sql, params, Long.class);
        return n == null ? 0 : n;
    }
}
