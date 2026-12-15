package com.poker.holdem.table.api;

import com.poker.holdem.table.PublicTables;
import com.poker.holdem.table.TableService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Live tables over REST, on any server (see {@link TableGateway}). Every change answers with the table as the caller now sees it; live
 * updates arrive over the WebSocket ({@code /ws}).
 */
@RestController
@RequestMapping("/api/tables")
public class TableController {

    private final TableService tables;
    private final TableGateway gateway;
    private final TableResponses responses;
    private final SocketTickets tickets;
    private final PublicTables publicTables;
    private final PlayDealer dealer;
    private final com.poker.holdem.table.PrivateTables privateTables;

    public TableController(TableService tables, TableGateway gateway, TableResponses responses,
                           SocketTickets tickets, PublicTables publicTables, PlayDealer dealer,
                           com.poker.holdem.table.PrivateTables privateTables) {
        this.dealer = dealer;
        this.privateTables = privateTables;
        this.tables = tables;
        this.gateway = gateway;
        this.responses = responses;
        this.tickets = tickets;
        this.publicTables = publicTables;
    }

    /** Every open public table, and the private tables the caller is a member of. */
    @GetMapping
    public List<TableSummaryResponse> list(@AuthenticationPrincipal Jwt jwt) {
        java.util.Set<Long> mine = privateTables.memberTableIds(userId(jwt));
        return tables.listTables().stream()
                .filter(t -> !t.info().isPrivateTable() || mine.contains(t.info().getId()))
                .map(responses::summary).toList();
    }

    /** The clock speeds players can pick, the default first. */
    @GetMapping("/speeds")
    public List<TableSpeedResponse> speeds() {
        return publicTables.speeds().stream().map(responses::speed).toList();
    }

    /** The public stake levels, each with its open tables at every speed. */
    @GetMapping("/levels")
    public List<StakeLevelResponse> levels() {
        return publicTables.levels().stream().map(l -> new StakeLevelResponse(l.level().id(), l.level().name(),
                l.level().smallBlind(), l.level().bigBlind(), l.level().ante(), l.level().minBuyIn(),
                l.level().maxBuyIn(), l.level().seats(), l.tables().stream().map(responses::summary).toList()))
                .toList();
    }

    /**
     * Deals the caller in at the stake level and clock speed (default: the first speed): the table
     * they sit at, else a free seat at the busiest table with room, else at a new table, buying in
     * with the level's maximum (or the whole balance when less).
     */
    @PostMapping("/levels/{levelId}/play")
    public PlayResponse play(@AuthenticationPrincipal Jwt jwt, @PathVariable String levelId,
                             @RequestParam(required = false) String speed) {
        return new PlayResponse(dealer.play(levelId, speed, userId(jwt)));
    }

    @GetMapping("/{tableId}")
    public TableStateResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        return gateway.state(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/seats")
    public TableStateResponse sitDown(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId,
                                      @Valid @RequestBody SitDownRequest request) {
        return gateway.sitDown(tableId, userId(jwt), request.seat(), request.buyIn());
    }

    /** Leaves the table between hands; the stack goes back to the chip balance. */
    @DeleteMapping("/{tableId}/seats/me")
    public TableStateResponse standUp(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        return gateway.standUp(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/sit-out")
    public TableStateResponse sitOut(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        return gateway.sitOut(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/sit-in")
    public TableStateResponse sitIn(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        return gateway.sitIn(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/actions")
    public TableStateResponse act(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId,
                                  @Valid @RequestBody ActionRequest request) {
        return gateway.act(tableId, userId(jwt), request.type(), request.amountOrZero());
    }

    /**
     * After a hand: turns face up the cards the caller kept hidden (won without a showdown, or
     * mucked), until the next hand starts.
     */
    @PostMapping("/{tableId}/show-cards")
    public TableStateResponse showCards(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        return gateway.showCards(tableId, userId(jwt));
    }

    @PostMapping("/socket-ticket")
    @ResponseStatus(HttpStatus.CREATED)
    public SocketTicketResponse socketTicket(@AuthenticationPrincipal Jwt jwt) {
        return new SocketTicketResponse(tickets.issue(userId(jwt)), SocketTickets.TTL.toSeconds());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
