package com.poker.holdem.admin;

import java.time.Instant;
import java.util.List;

/** What Admin › Deploy shows. */
public final class DeployResponses {

    private DeployResponses() {}

    /**
     * The Deploy tab.
     *
     * @param live what the site runs now, null until the helper has seen a running backend
     * @param newest the newest master commit with released images (CI passed), null if none found
     * @param upToDate whether the site runs the newest release
     * @param current the deploy waiting or running, null if none
     * @param recent the latest finished or cancelled deploys, newest first
     * @param steps the deploy's steps in order; {@link DeployResponse#step()} counts from 1
     */
    public record DeployOverviewResponse(DeployHelperResponse helper, DeployLiveResponse live,
                                         DeployReleaseResponse newest, boolean upToDate, DeployResponse current,
                                         List<DeployResponse> recent, List<String> steps) {}

    /**
     * The deploy helper on the server (a systemd timer).
     *
     * @param lastSeenAt its last check-in, null if it never checked in
     * @param online whether it checked in recently enough to start a deploy
     */
    public record DeployHelperResponse(Instant lastSeenAt, boolean online) {}

    /**
     * @param pr the pull request it merged, null for a commit that isn't a GitHub merge
     * @param deployedAt when a recorded deploy of this version finished, null if none was recorded
     */
    public record DeployLiveResponse(String version, String title, Integer pr, Instant deployedAt) {}

    /**
     * @param mergedAt when it was released: its version tag's date
     * @param changes the merges since the live version, newest first (empty if not known)
     */
    public record DeployReleaseResponse(String version, String title, Integer pr, Instant mergedAt,
                                        List<DeployChangeResponse> changes) {}

    /** @param migration whether it changes the database (a new Flyway migration) */
    public record DeployChangeResponse(Integer pr, String title, boolean migration) {}

    /**
     * One deploy.
     *
     * @param requestedBy the admin who pressed Deploy latest, null if run from the command line
     * @param step the step it's on or stopped at, from 1; null before the first
     * @param error why it failed, null otherwise
     */
    public record DeployResponse(long id, String version, DeployStatus status, String requestedBy, String note,
                                 Instant requestedAt, Instant startedAt, Instant finishedAt, Integer step,
                                 String error) {}
}
