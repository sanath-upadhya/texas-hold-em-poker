package com.poker.holdem.admin;

import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.practice.BotDifficulty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** What the Bots tab sends. */
public final class BotRequests {

    private BotRequests() {}

    /** Switches these difficulties to a brain, with an optional reason for the activity log. */
    public record SetBotBrainRequest(
            @NotEmpty @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<BotDifficulty> difficulties,
            @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BotBrain brain,
            @Size(max = 200) String reason) {}

    /** Goes back to an older version's numbers (0 = the Rules numbers). */
    public record BotRollbackRequest(
            @Min(0) @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int version,
            @Size(max = 200) String reason) {}

    /** Pauses or resumes the nightly tuning. */
    public record BotTuningPauseRequest(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean paused) {}
}
