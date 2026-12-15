package com.poker.holdem.leaderboard;

import com.poker.holdem.persistence.entity.Avatar;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Ranks players by net chips won in the period's hands at the public tables. Private-table hands
 * don't count (friends could pass chips to each other to climb), practice hands are never saved,
 * and top-ups and buy-ins aren't hands. Ties go to more hands won, then the name. Deleted accounts keep their place as "Deleted player". Each period's ranking is
 * worked out at most once a minute per server.
 */
@Service
public class LeaderboardService {

    static final String DELETED_PLAYER = "Deleted player";
    static final int TOP = 50;
    static final Duration CACHE_FOR = Duration.ofMinutes(1);

    private static final String RANKING = """
            SELECT u.id, u.username, u.avatar, u.deleted_at IS NOT NULL AS deleted,
                   t.net, t.played, t.won
            FROM (
                SELECT hp.user_id,
                       sum(hp.net_result) AS net,
                       count(*) AS played,
                       count(*) FILTER (WHERE EXISTS (
                           SELECT 1 FROM pot_winners w JOIN pots p ON p.id = w.pot_id
                           WHERE p.hand_id = hp.hand_id AND w.user_id = hp.user_id)) AS won
                FROM hand_players hp JOIN hands h ON h.id = hp.hand_id
                JOIN poker_tables pt ON pt.id = h.table_id
                WHERE h.ended_at >= :from AND pt.host_user_id IS NULL
                GROUP BY hp.user_id
            ) t JOIN users u ON u.id = t.user_id
            ORDER BY t.net DESC, t.won DESC, lower(u.username), u.id
            """;

    private record Row(UUID userId, String name, Avatar avatar, boolean deleted, long net, long played, long won) {
    }

    private record Ranking(Instant computedAt, Instant start, List<Row> rows) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final Map<LeaderboardPeriod, Ranking> cache = new ConcurrentHashMap<>();

    public LeaderboardService(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public LeaderboardResponse leaderboard(LeaderboardPeriod period, UUID userId) {
        Instant now = clock.instant();
        Instant start = period.start(now);
        List<Row> rows = ranking(period, start, now);

        List<LeaderboardEntryResponse> top = new ArrayList<>();
        LeaderboardEntryResponse you = null;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            boolean isYou = row.userId().equals(userId);
            if (i < TOP || isYou) {
                LeaderboardEntryResponse entry = entry(i + 1, row, isYou);
                if (i < TOP) {
                    top.add(entry);
                }
                if (isYou) {
                    you = entry;
                }
            }
            if (i >= TOP && you != null) {
                break;
            }
        }
        return new LeaderboardResponse(period, start, period.end(now), top, you);
    }

    /** Forgets the cached rankings (for tests). */
    void clearCache() {
        cache.clear();
    }

    private List<Row> ranking(LeaderboardPeriod period, Instant start, Instant now) {
        Ranking cached = cache.get(period);
        // A new period means a new board, even if the cached one is less than a minute old.
        if (cached != null && cached.computedAt().plus(CACHE_FOR).isAfter(now)
                && !cached.computedAt().isAfter(now) && Objects.equals(cached.start(), start)) {
            return cached.rows();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("from", Timestamp.from(start == null ? Instant.EPOCH : start));
        List<Row> rows = jdbc.query(RANKING, params, (rs, n) -> new Row(
                rs.getObject("id", UUID.class),
                rs.getString("username"),
                rs.getString("avatar") == null ? null : Avatar.valueOf(rs.getString("avatar")),
                rs.getBoolean("deleted"),
                rs.getLong("net"),
                rs.getLong("played"),
                rs.getLong("won")));
        cache.put(period, new Ranking(now, start, List.copyOf(rows)));
        return rows;
    }

    private static LeaderboardEntryResponse entry(int rank, Row row, boolean you) {
        return new LeaderboardEntryResponse(rank,
                row.deleted() ? DELETED_PLAYER : row.name(),
                row.deleted() ? null : row.avatar(),
                row.deleted(), you, row.net(), row.played(), row.won());
    }
}
