package com.poker.holdem.table.api;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Live tables over REST. Every change answers with the table as the caller now sees it; live
 * updates arrive over the WebSocket ({@code /ws}).
 */
@RestController
@RequestMapping("/api/tables")
public class TableController {

    private final TableService tables;
    private final TableResponses responses;
    private final SocketTickets tickets;

    public TableController(TableService tables, TableResponses responses, SocketTickets tickets) {
        this.tables = tables;
        this.responses = responses;
        this.tickets = tickets;
    }

    @GetMapping
    public List<TableSummaryResponse> list() {
        return tables.listTables().stream().map(responses::summary).toList();
    }

    @GetMapping("/{tableId}")
    public TableStateResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        return state(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/seats")
    public TableStateResponse sitDown(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId,
                                      @Valid @RequestBody SitDownRequest request) {
        tables.sitDown(tableId, userId(jwt), request.seat(), request.buyIn());
        return state(tableId, userId(jwt));
    }

    /** Leaves the table between hands; the stack goes back to the chip balance. */
    @DeleteMapping("/{tableId}/seats/me")
    public TableStateResponse standUp(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        tables.standUp(tableId, userId(jwt));
        return state(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/sit-out")
    public TableStateResponse sitOut(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        tables.sitOut(tableId, userId(jwt));
        return state(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/sit-in")
    public TableStateResponse sitIn(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId) {
        tables.sitIn(tableId, userId(jwt));
        return state(tableId, userId(jwt));
    }

    @PostMapping("/{tableId}/actions")
    public TableStateResponse act(@AuthenticationPrincipal Jwt jwt, @PathVariable long tableId,
                                  @Valid @RequestBody ActionRequest request) {
        tables.act(tableId, userId(jwt), request.type(), request.amountOrZero());
        return state(tableId, userId(jwt));
    }

    @PostMapping("/socket-ticket")
    @ResponseStatus(HttpStatus.CREATED)
    public SocketTicketResponse socketTicket(@AuthenticationPrincipal Jwt jwt) {
        return new SocketTicketResponse(tickets.issue(userId(jwt)), SocketTickets.TTL.toSeconds());
    }

    private TableStateResponse state(long tableId, UUID userId) {
        return responses.state(tableId, tables.view(tableId, userId), userId.toString(), tables.turnClock(tableId));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
