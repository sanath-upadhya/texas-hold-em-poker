package com.poker.holdem.admin;

import com.poker.holdem.admin.DeployResponses.DeployChangeResponse;
import com.poker.holdem.admin.DeployResponses.DeployHelperResponse;
import com.poker.holdem.admin.DeployResponses.DeployLiveResponse;
import com.poker.holdem.admin.DeployResponses.DeployOverviewResponse;
import com.poker.holdem.admin.DeployResponses.DeployReleaseResponse;
import com.poker.holdem.admin.DeployResponses.DeployResponse;
import io.github.sanathupadhya.webbasics.ConflictException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin console's Deploy tab. The app never runs anything on the server: Deploy latest adds a
 * REQUESTED row to {@code deploys}, and the deploy helper on the server ({@code scripts/deploy-helper.sh},
 * a systemd timer) starts it within a minute with {@code scripts/deploy.sh}, which records its progress.
 * The helper also writes what's live and the newest release ({@code deploy_helper}, {@code deploy_changes})
 * each time it checks in.
 */
@Service
public class AdminDeploys {

    private static final Logger log = LoggerFactory.getLogger(AdminDeploys.class);

    /** The helper checks in every minute; after this long without, deploys can't start. */
    static final Duration HELPER_TIMEOUT = Duration.ofMinutes(3);
    static final int RECENT = 10;

    /** scripts/deploy.sh's steps, in order (its STEP_NAMES). */
    static final List<String> STEPS = List.of(
            "Pull the new images",
            "Back up the database",
            "Update OpenBao, Postgres, Valkey and logs",
            "Replace backend 1",
            "Replace backend 2",
            "Replace the website",
            "Reload HTTPS");

    private static final String SELECT_DEPLOY = """
            SELECT d.id, d.version, d.status, d.requested_by, d.note, d.requested_at, d.started_at,
                   d.finished_at, d.step, d.error, u.username, u.deleted_at IS NOT NULL AS deleted
            FROM deploys d LEFT JOIN users u ON u.id = d.requested_by
            """;

    private record Helper(Instant seenAt, String liveVersion, String liveTitle, Integer livePr,
                          String newestVersion, String newestCommit, String newestTitle, Integer newestPr,
                          Instant newestMergedAt) {}

    private final JdbcClient jdbc;
    private final AdminLog adminLog;
    private final Clock clock;

    public AdminDeploys(JdbcClient jdbc, AdminLog adminLog, Clock clock) {
        this.jdbc = jdbc;
        this.adminLog = adminLog;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DeployOverviewResponse overview() {
        Optional<Helper> helper = helper();
        Instant seenAt = helper.map(Helper::seenAt).orElse(null);
        boolean online = seenAt != null && seenAt.isAfter(clock.instant().minus(HELPER_TIMEOUT));

        DeployLiveResponse live = helper.filter(h -> h.liveVersion() != null)
                .map(h -> new DeployLiveResponse(h.liveVersion(), h.liveTitle(), h.livePr(), deployedAt(h.liveVersion())))
                .orElse(null);
        DeployReleaseResponse newest = helper.filter(h -> h.newestVersion() != null)
                .map(h -> new DeployReleaseResponse(h.newestVersion(), h.newestTitle(), h.newestPr(),
                        h.newestMergedAt(), changes()))
                .orElse(null);
        boolean upToDate = live != null && newest != null && live.version().equals(newest.version());

        DeployResponse current = jdbc.sql(SELECT_DEPLOY + "WHERE d.status IN ('REQUESTED', 'RUNNING') ORDER BY d.id DESC LIMIT 1")
                .query(AdminDeploys::deploy).optional().orElse(null);
        List<DeployResponse> recent = jdbc.sql(SELECT_DEPLOY
                        + "WHERE d.status NOT IN ('REQUESTED', 'RUNNING') ORDER BY d.id DESC LIMIT :n")
                .param("n", RECENT).query(AdminDeploys::deploy).list();
        return new DeployOverviewResponse(new DeployHelperResponse(seenAt, online), live, newest, upToDate,
                current, recent, STEPS);
    }

    /** Deploy latest: a REQUESTED deploy of the newest release, for the helper to start. */
    @Transactional
    public DeployOverviewResponse request(UUID adminId, String note) {
        DeployOverviewResponse now = overview();
        if (!now.helper().online()) {
            throw new ConflictException("deploy",
                    "The server's deploy helper isn't checking in, so a deploy can't start. Check it on the server");
        }
        if (now.newest() == null) {
            throw new ConflictException("deploy", "No released version was found to deploy");
        }
        if (now.upToDate()) {
            throw new ConflictException("deploy", "The live site already runs the newest release");
        }
        if (now.current() != null) {
            throw new ConflictException("deploy", "A deploy is already waiting or running");
        }
        String version = now.newest().version();
        String commit = helper().map(Helper::newestCommit).orElse(null);
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        Instant at = clock.instant();
        try {
            jdbc.sql("""
                    INSERT INTO deploys (version, commit_sha, status, requested_by, note, requested_at)
                    VALUES (:version, :commit, 'REQUESTED', :admin, :note, :at)
                    """)
                    .param("version", version).param("commit", commit).param("admin", adminId)
                    .param("note", cleanNote).param("at", Timestamp.from(at))
                    .update();
        } catch (DuplicateKeyException e) {
            throw new ConflictException("deploy", "A deploy is already waiting or running");
        }
        adminLog.untargeted(adminId, AdminActionType.DEPLOY, version, cleanNote, at);
        log.info("Deploy requested: version={} admin={}", version, adminId);
        return overview();
    }

    /** Cancels the deploy that's waiting for the helper. */
    @Transactional
    public DeployOverviewResponse cancel(UUID adminId) {
        Instant at = clock.instant();
        Optional<String> version = jdbc.sql("""
                UPDATE deploys SET status = 'CANCELLED', finished_at = :at
                WHERE status = 'REQUESTED' RETURNING version
                """)
                .param("at", Timestamp.from(at)).query(String.class).optional();
        if (version.isEmpty()) {
            throw new ConflictException("deploy", "No deploy is waiting. It may have started already");
        }
        adminLog.untargeted(adminId, AdminActionType.DEPLOY_CANCEL, version.get(), null, at);
        log.info("Deploy cancelled: version={} admin={}", version.get(), adminId);
        return overview();
    }

    private Optional<Helper> helper() {
        return jdbc.sql("""
                SELECT seen_at, live_version, live_title, live_pr, newest_version, newest_commit, newest_title,
                       newest_pr, newest_merged_at
                FROM deploy_helper WHERE id = 1
                """)
                .query((rs, i) -> new Helper(instant(rs, "seen_at"), rs.getString("live_version"),
                        rs.getString("live_title"), integer(rs, "live_pr"), rs.getString("newest_version"),
                        rs.getString("newest_commit"), rs.getString("newest_title"), integer(rs, "newest_pr"),
                        instant(rs, "newest_merged_at")))
                .optional();
    }

    private List<DeployChangeResponse> changes() {
        return jdbc.sql("SELECT pr, title, migration FROM deploy_changes ORDER BY position")
                .query((rs, i) -> new DeployChangeResponse(integer(rs, "pr"), rs.getString("title"),
                        rs.getBoolean("migration")))
                .list();
    }

    private Instant deployedAt(String version) {
        return jdbc.sql("""
                SELECT finished_at FROM deploys WHERE version = :v AND status = 'SUCCEEDED'
                ORDER BY finished_at DESC LIMIT 1
                """)
                .param("v", version).query((rs, i) -> instant(rs, "finished_at")).optional().orElse(null);
    }

    private static DeployResponse deploy(ResultSet rs, int i) throws SQLException {
        String by = rs.getObject("requested_by") == null ? null
                : rs.getBoolean("deleted") ? AdminLog.DELETED_PLAYER : rs.getString("username");
        return new DeployResponse(rs.getLong("id"), rs.getString("version"), DeployStatus.valueOf(rs.getString("status")),
                by, rs.getString("note"), instant(rs, "requested_at"), instant(rs, "started_at"),
                instant(rs, "finished_at"), integer(rs, "step"), rs.getString("error"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        int v = rs.getInt(column);
        return rs.wasNull() ? null : v;
    }
}
