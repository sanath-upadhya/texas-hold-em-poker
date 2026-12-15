package com.poker.holdem.coach;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The logged-in player's Coach page. Only ever their own. */
@RestController
@RequestMapping("/api/coach")
public class CoachController {

    private final CoachService coach;

    public CoachController(CoachService coach) {
        this.coach = coach;
    }

    /**
     * How the player plays and what to work on. {@code source}: real (public and private tables),
     * practice or both; {@code period}: 30, 90 (days) or all. 400 for anything else.
     */
    @GetMapping
    public CoachReportResponse page(@AuthenticationPrincipal Jwt jwt,
                              @RequestParam(defaultValue = "real") String source,
                              @RequestParam(defaultValue = "90") String period) {
        return coach.page(UUID.fromString(jwt.getSubject()), source, period);
    }
}
