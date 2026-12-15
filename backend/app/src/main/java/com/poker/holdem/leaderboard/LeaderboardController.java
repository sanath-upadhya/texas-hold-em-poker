package com.poker.holdem.leaderboard;

import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Players ranked by chips won at the public tables. */
@RestController
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

    private final LeaderboardService leaderboard;

    public LeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    /**
     * The top 50 for {@code period} ({@code week}, the default, {@code month} or {@code all}), plus
     * the logged-in user's own line wherever they rank. Updated at most once a minute.
     */
    @GetMapping
    public LeaderboardResponse get(@AuthenticationPrincipal Jwt jwt,
                                   @RequestParam(defaultValue = "week") String period) {
        LeaderboardPeriod p = LeaderboardPeriod.parse(period);
        if (p == null) {
            throw new InvalidFieldException("period", "Period must be week, month or all");
        }
        return leaderboard.leaderboard(p, UUID.fromString(jwt.getSubject()));
    }
}
