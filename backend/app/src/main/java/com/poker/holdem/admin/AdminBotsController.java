package com.poker.holdem.admin;

import com.poker.holdem.admin.BotRequests.BotRollbackRequest;
import com.poker.holdem.admin.BotRequests.BotTuningPauseRequest;
import com.poker.holdem.admin.BotRequests.SetBotBrainRequest;
import com.poker.holdem.admin.BotResponses.BotHistoryResponse;
import com.poker.holdem.admin.BotResponses.BotsOverviewResponse;
import com.poker.holdem.table.practice.BotDifficulty;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The admin console's Bots tab (SecurityConfig: {@code /api/admin/**} needs the Admin role). */
@RestController
@RequestMapping("/api/admin/bots")
public class AdminBotsController {

    private final AdminBots bots;

    public AdminBotsController(AdminBots bots) {
        this.bots = bots;
    }

    /** Each difficulty's brain and week against people, and the nightly tuning. */
    @GetMapping
    public BotsOverviewResponse overview() {
        return bots.overview();
    }

    /**
     * Switches the listed difficulties to a brain (400 for MODEL while no running
     * server has a trained model loaded). Tables switch from their next hand. Returns the updated overview.
     */
    @PutMapping("/brains")
    public BotsOverviewResponse setBrain(@AuthenticationPrincipal Jwt jwt,
                                         @Valid @RequestBody SetBotBrainRequest request) {
        return bots.setBrain(adminId(jwt), request.difficulties(), request.brain(), request.reason());
    }

    /** Pauses or resumes the nightly tuning. Returns the updated overview. */
    @PutMapping("/tuning")
    public BotsOverviewResponse setTuning(@AuthenticationPrincipal Jwt jwt,
                                          @Valid @RequestBody BotTuningPauseRequest request) {
        return bots.setTuningPaused(adminId(jwt), request.paused());
    }

    /** Starts a tuning run now, in the background. 409 if paused or one is already going. */
    @PostMapping("/tuning/run")
    public BotsOverviewResponse runTuning(@AuthenticationPrincipal Jwt jwt) {
        return bots.runTuningNow(adminId(jwt));
    }

    /** A difficulty's tuning history, newest first, ending with v0 (the Rules numbers). */
    @GetMapping("/{difficulty}/history")
    public BotHistoryResponse history(@PathVariable BotDifficulty difficulty) {
        return bots.history(difficulty);
    }

    /**
     * Goes back to an older version's numbers, as a new version. 404 for an unknown version, 409 if
     * those numbers are in use already. Returns the updated history.
     */
    @PostMapping("/{difficulty}/rollback")
    public BotHistoryResponse rollback(@AuthenticationPrincipal Jwt jwt, @PathVariable BotDifficulty difficulty,
                                       @Valid @RequestBody BotRollbackRequest request) {
        return bots.rollback(adminId(jwt), difficulty, request.version(), request.reason());
    }

    private static UUID adminId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
