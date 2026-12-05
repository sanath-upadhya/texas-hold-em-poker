package com.poker.holdem.table.api;

import com.poker.holdem.table.PrivateTables;
import com.poker.holdem.table.PrivateTables.PrivateTable;
import com.poker.holdem.table.practice.PracticeTables;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Private tables: a player opens one and invites friends with its link ({@code /join/{code}}).
 * Joining makes you a member; only members see the table here and in {@code GET /api/tables}, and
 * only they can open it through {@code /api/tables/{id}} and the WebSocket (others get 404). Play
 * goes through those like at any table, with buy-ins from the chip balance. Hands there show in
 * the hand history but don't count on the leaderboard.
 */
@RestController
@RequestMapping("/api/private-tables")
public class PrivateTableController {

    static final String DELETED_PLAYER = "Deleted player";

    private final PrivateTables privateTables;

    public PrivateTableController(PrivateTables privateTables) {
        this.privateTables = privateTables;
    }

    /** The choices for a new private table. */
    @GetMapping("/options")
    public PrivateTableOptionsResponse options() {
        return new PrivateTableOptionsResponse(privateTables.properties().minSeats(),
                privateTables.properties().maxSeats(),
                privateTables.blinds().stream()
                        .map(l -> new PrivateTableBlindsResponse(l.id(), l.smallBlind(), l.bigBlind(), l.ante(),
                                l.minBuyIn(), l.maxBuyIn(),
                                Math.clamp(l.seats(), privateTables.properties().minSeats(),
                                        privateTables.properties().maxSeats())))
                        .toList(),
                privateTables.speeds().stream()
                        .map(s -> new TableSpeedResponse(s.id(), s.name(), s.clock().actionTimeout().toSeconds(),
                                s.clock().timeBank().toSeconds()))
                        .toList());
    }

    /** The open private tables you host or joined: the one you host first. */
    @GetMapping
    public List<PrivateTableResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        UUID user = userId(jwt);
        return privateTables.mine(user).stream().map(t -> response(t, user)).toList();
    }

    /**
     * Opens a private table you host (one at a time: 409 if you have one open already). Then
     * share its {@code inviteCode} and sit down through {@code /api/tables/{id}/seats}.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PrivateTableResponse create(@AuthenticationPrincipal Jwt jwt,
                                       @Valid @RequestBody CreatePrivateTableRequest request) {
        UUID user = userId(jwt);
        String speed = request.speed() == null || request.speed().isBlank()
                ? privateTables.speeds().getFirst().id() : request.speed();
        long id = privateTables.create(user, request.name(), request.levelId(), request.seats(), speed);
        return response(privateTables.get(id, user), user);
    }

    /** One of your private tables (404 if you aren't a member or it has closed). */
    @GetMapping("/{tableId}")
    public PrivateTableResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        UUID user = userId(jwt);
        return response(privateTables.get(tableId, user), user);
    }

    /** Host only: a new invite code. The old link stops working; players who joined stay. */
    @PostMapping("/{tableId}/invite-code")
    public PrivateTableResponse newInviteCode(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        UUID user = userId(jwt);
        return response(privateTables.newCode(tableId, user), user);
    }

    /**
     * Host only: closes the table, at once if nobody sits there, else after the running hand.
     * Everyone's stack goes back to their balance.
     */
    @PostMapping("/{tableId}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        privateTables.close(tableId, userId(jwt));
    }

    /** What an invite link shows: 404 if the code is unknown, was replaced, or its table closed. */
    @GetMapping("/invites/{code}")
    public PrivateTableInviteResponse invite(@AuthenticationPrincipal Jwt jwt, @PathVariable String code) {
        PrivateTable t = privateTables.byCode(code);
        Clock clock = clock(t.speed());
        return new PrivateTableInviteResponse(t.id(), t.name(), hostName(t), t.hostDeleted() ? null : t.hostAvatar(),
                t.smallBlind(), t.bigBlind(), t.ante(), t.minBuyIn(), t.maxBuyIn(), t.maxSeats(), t.players(),
                t.speed(), clock.name(), clock.actionSeconds(), clock.timeBankSeconds(),
                privateTables.isMember(t.id(), userId(jwt)), t.closing());
    }

    /** Joins the table behind an invite code, so you can sit down there (joining twice is fine). */
    @PostMapping("/invites/{code}/join")
    public PrivateTableResponse join(@AuthenticationPrincipal Jwt jwt, @PathVariable String code) {
        UUID user = userId(jwt);
        return response(privateTables.join(code, user), user);
    }

    private record Clock(String name, long actionSeconds, long timeBankSeconds) {}

    private Clock clock(String speedId) {
        return privateTables.speeds().stream().filter(s -> s.id().equals(speedId)).findFirst()
                .map(s -> new Clock(s.name(), s.clock().actionTimeout().toSeconds(), s.clock().timeBank().toSeconds()))
                .orElseGet(() -> {
                    PracticeTables.Speed first = privateTables.speeds().getFirst();
                    return new Clock(speedId, first.clock().actionTimeout().toSeconds(),
                            first.clock().timeBank().toSeconds());
                });
    }

    private static String hostName(PrivateTable t) {
        return t.hostDeleted() ? DELETED_PLAYER : t.hostName();
    }

    private PrivateTableResponse response(PrivateTable t, UUID user) {
        Clock clock = clock(t.speed());
        return new PrivateTableResponse(t.id(), t.name(), t.hostedBy(user), hostName(t),
                t.hostDeleted() ? null : t.hostAvatar(), t.inviteCode(), t.smallBlind(), t.bigBlind(), t.ante(),
                t.minBuyIn(), t.maxBuyIn(), t.maxSeats(), t.players(), t.speed(), clock.name(), clock.actionSeconds(),
                clock.timeBankSeconds(), t.closing());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
