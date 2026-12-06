package com.poker.holdem.admin;

import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.practice.BotDifficulty;
import java.time.Instant;
import java.util.List;

/** What the admin console's Bots tab shows. */
public final class BotResponses {

    private BotResponses() {}

    /**
     * The Bots tab.
     *
     * @param modelAvailable whether a trained model is loaded; until then Model can't be picked
     */
    public record BotsOverviewResponse(List<BotDifficultyResponse> difficulties, BotTuningResponse tuning,
                                       boolean modelAvailable) {}

    /**
     * One difficulty.
     *
     * @param goal what tuning aims for, in words ("people win 10 to 30 bb/100")
     * @param handsThisWeek practice hands in the last 7 days where every bot was this difficulty
     * @param peopleBbPer100 people's win rate in those hands, null with none
     * @param tunedVersion the newest tuned version, 0 if never tuned (the Rules numbers)
     * @param tunedAt when that version was made, null if never tuned
     */
    public record BotDifficultyResponse(BotDifficulty difficulty, String name, BotBrain brain, String goal,
                                        int handsThisWeek, Double peopleBbPer100, int tunedVersion,
                                        Instant tunedAt) {}

    /**
     * Nightly tuning.
     *
     * @param enabled false if the server has tuning switched off ({@code app.bot-learning.tuning.enabled})
     * @param schedule when it runs, in words ("Every night at 4:00 AM UTC")
     * @param lastRunAt null if it never ran
     * @param lastRun each difficulty's outcome in the last run
     * @param runningSince when the run going on now started; null if none is
     */
    public record BotTuningResponse(boolean enabled, boolean paused, String schedule, Instant lastRunAt,
                                    List<BotTuningRunResponse> lastRun, Instant runningSince) {}

    /** {@code outcome}: CHANGED, NO_CHANGE, SKIPPED or FAILED; {@code detail} in plain words. */
    public record BotTuningRunResponse(BotDifficulty difficulty, String outcome, String detail, Integer version,
                                       int hands) {}

    /** A difficulty's tuning history, newest first, ending with v0 (the Rules numbers). */
    public record BotHistoryResponse(BotDifficulty difficulty, String name, BotBrain brain, String goal,
                                     int latestVersion, List<BotVersionResponse> versions) {}

    /**
     * One version.
     *
     * @param source TUNING, ROLLBACK or RULES (v0)
     * @param createdAt null for v0
     * @param testResult for tuning, how it did in the test matches
     * @param rolledBackTo for a rollback, the version whose numbers it took
     * @param createdBy for a rollback, the admin ("Deleted player" once deleted)
     * @param note for a rollback, the admin's reason
     * @param latest whether Tuned bots play this version now
     */
    public record BotVersionResponse(int version, String source, Instant createdAt, List<BotChangeResponse> changes,
                                     int handsUsed, String testResult, Integer rolledBackTo, String createdBy,
                                     String note, boolean latest) {}

    /** A number that moved: {@code description} is the plain words for it. */
    public record BotChangeResponse(String param, String description, double from, double to) {}
}
