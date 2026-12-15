package com.poker.holdem.history;

import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The logged-in user's hand history: hands they played at public and private tables, and practice hands. */
@RestController
@RequestMapping("/api/hands")
public class HandHistoryController {

    private final HandHistoryService history;
    private final PracticeHands practice;

    public HandHistoryController(HandHistoryService history, PracticeHands practice) {
        this.history = history;
        this.practice = practice;
    }

    /**
     * The user's hands, newest first, {@code size} at a time (at most 50). For the next page pass
     * the last hand's id as {@code before}. {@code source=practice} lists practice hands instead
     * (negative ids, the last 90 days).
     */
    @GetMapping
    public HandListResponse list(@AuthenticationPrincipal Jwt jwt,
                                 @RequestParam(required = false) Long before,
                                 @RequestParam(defaultValue = "20") int size,
                                 @RequestParam(defaultValue = "real") String source) {
        return switch (source) {
            case "real" -> history.list(userId(jwt), before, size);
            case "practice" -> practice.list(userId(jwt), before, size);
            default -> throw new InvalidFieldException("source", "Pick real or practice");
        };
    }

    /** Hands played, hands won and net chips over all of the user's hands. */
    @GetMapping("/stats")
    public HandStatsResponse stats(@AuthenticationPrincipal Jwt jwt) {
        return history.stats(userId(jwt));
    }

    /**
     * One hand with every move. 404 unless the user played in it. Other players' cards are only
     * included if they were shown. A negative id is a practice hand.
     */
    @GetMapping("/{handId}")
    public HandDetailResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long handId) {
        return handId < 0 ? practice.get(userId(jwt), handId) : history.get(userId(jwt), handId);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
