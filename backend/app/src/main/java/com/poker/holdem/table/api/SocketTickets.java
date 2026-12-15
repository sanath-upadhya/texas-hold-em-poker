package com.poker.holdem.table.api;

import com.poker.holdem.table.bus.TableBus;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * One-time tickets for opening the WebSocket. Browsers can't send an {@code Authorization} header
 * on a WebSocket, and a JWT in the URL would end up in access logs, so the client first trades
 * its JWT for a short-lived ticket over REST. Tickets are kept on the {@link TableBus} (Valkey
 * with several servers), so a ticket from one server opens a socket on any other.
 */
@Component
public class SocketTickets {

    static final Duration TTL = Duration.ofSeconds(30);

    private final SecureRandom random = new SecureRandom();
    private final TableBus bus;

    public SocketTickets(TableBus bus) {
        this.bus = bus;
    }

    public String issue(UUID userId) {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        bus.putTicket(ticket, userId, TTL);
        return ticket;
    }

    /** The ticket's user, if it is valid; a ticket works once. */
    public Optional<UUID> redeem(String ticket) {
        return ticket == null || ticket.isBlank() ? Optional.empty() : bus.takeTicket(ticket);
    }
}
