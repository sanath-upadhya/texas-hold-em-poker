package com.poker.holdem.table.api;

import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.user.UserService;
import com.poker.holdem.table.practice.BotSetup;
import com.poker.holdem.table.practice.PracticeRoutes;
import com.poker.holdem.table.practice.PracticeTables;
import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Practice tables: one player against bots with free practice chips; the chip balance is never
 * used. Once open, a practice table is played like any table, through {@code /api/tables/{id}}
 * and the WebSocket. Each player has at most one.
 */
@RestController
@RequestMapping("/api/practice")
public class PracticeController {

    private final PracticeTables practice;
    private final PracticeRoutes routes;
    private final TableGateway gateway;
    private final UserRepository users;
    private final UserService userService;

    public PracticeController(PracticeTables practice, PracticeRoutes routes, TableGateway gateway,
                              UserRepository users, UserService userService) {
        this.practice = practice;
        this.routes = routes;
        this.gateway = gateway;
        this.users = users;
        this.userService = userService;
    }

    /** The choices for a new practice table. */
    @GetMapping("/options")
    public PracticeOptionsResponse options() {
        return new PracticeOptionsResponse(practice.properties().maxBots(), practice.properties().startingBigBlinds(),
                Arrays.stream(BotDifficulty.values())
                        .map(d -> new PracticeDifficultyResponse(d, d.displayName(), d.available()))
                        .toList(),
                practice.blinds().stream()
                        .map(l -> new PracticeBlindsResponse(l.id(), l.smallBlind(), l.bigBlind()))
                        .toList(),
                practice.speeds().stream()
                        .map(s -> new TableSpeedResponse(s.id(), s.name(), s.clock().actionTimeout().toSeconds(),
                                s.clock().timeBank().toSeconds()))
                        .toList());
    }

    /** The caller's practice table; 404 if they have none (or it has ended). */
    @GetMapping
    public PracticeTableResponse current(@AuthenticationPrincipal Jwt jwt) {
        UUID user = userId(jwt);
        long tableId = routes.tableOf(user).orElseThrow(() -> new NoSuchElementException("No practice table"));
        gateway.state(tableId, user); // still running? (throws 404 if its server is gone)
        return new PracticeTableResponse(tableId);
    }

    /** Opens a practice table for the caller, ending their old one. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PracticeTableResponse start(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PracticeRequest request) {
        UUID userId = userId(jwt);
        UserEntity user = users.findById(userId).orElseThrow(() -> new NoSuchElementException("Unknown user"));
        routes.tableOf(userId).ifPresent(old -> endQuietly(old, userId));
        try {
            long tableId = practice.open(userId, user.getUsername(), user.getAvatar(),
                    new PracticeTables.Setup(request.levelId(), request.speed(), request.bots().stream()
                            .map(b -> new BotSetup(b.difficulty(), b.style())).toList()), user.isCoachHints());
            return new PracticeTableResponse(tableId);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Ends the caller's practice table. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@AuthenticationPrincipal Jwt jwt) {
        UUID user = userId(jwt);
        long tableId = routes.tableOf(user).orElseThrow(() -> new NoSuchElementException("No practice table"));
        gateway.endPractice(tableId, user);
    }

    /** Between hands, refills the caller's stack at their practice table, free. */
    @PostMapping("/rebuy")
    public TableStateResponse rebuy(@AuthenticationPrincipal Jwt jwt) {
        UUID user = userId(jwt);
        long tableId = routes.tableOf(user).orElseThrow(() -> new NoSuchElementException("No practice table"));
        return gateway.practiceRebuy(tableId, user);
    }

    /**
     * Turns the caller's practice coach on or off (saved for their next practice tables too) and,
     * if they have a practice table, there at once. {@code table} is that table's state after it
     * (with the hint, if it's their turn), or null without one.
     */
    @PutMapping("/coach")
    public PracticeCoachResponse coach(@AuthenticationPrincipal Jwt jwt,
                                       @Valid @RequestBody PracticeCoachRequest request) {
        UUID user = userId(jwt);
        boolean on = userService.setCoachHints(user, request.on()).coachHints();
        TableStateResponse table = null;
        java.util.Optional<Long> tableId = routes.tableOf(user);
        if (tableId.isPresent()) {
            try {
                table = gateway.practiceCoach(tableId.get(), user, on);
            } catch (NoSuchElementException e) {
                table = null; // it ended meanwhile; the setting is saved
            }
        }
        return new PracticeCoachResponse(on, table);
    }

    private void endQuietly(long tableId, UUID user) {
        try {
            gateway.endPractice(tableId, user);
        } catch (RuntimeException e) {
            routes.delete(tableId); // its server closes it on its next sweep
        }
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
