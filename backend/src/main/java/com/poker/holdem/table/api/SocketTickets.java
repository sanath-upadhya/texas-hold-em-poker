package com.poker.holdem.table.api;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * One-time tickets for opening the WebSocket. Browsers can't send an {@code Authorization} header
 * on a WebSocket, and a JWT in the URL would end up in access logs, so the client first trades
 * its JWT for a short-lived ticket over REST.
 *
 * <p>Kept in memory, so a ticket only works on the server that issued it. Milestone 3 moves them
 * to Valkey so any server can accept them.
 */
@Component
public class SocketTickets {

    static final Duration TTL = Duration.ofSeconds(30);

    private record Entry(UUID userId, Instant expiresAt) {}

    private final Map<String, Entry> tickets = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public SocketTickets(Clock clock) {
        this.clock = clock;
    }

    public String issue(UUID userId) {
        Instant now = clock.instant();
        tickets.values().removeIf(e -> e.expiresAt().isBefore(now));
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tickets.put(ticket, new Entry(userId, now.plus(TTL)));
        return ticket;
    }

    /** The ticket's user, if it is valid; a ticket works once. */
    public Optional<UUID> redeem(String ticket) {
        if (ticket == null) {
            return Optional.empty();
        }
        Entry entry = tickets.remove(ticket);
        if (entry == null || entry.expiresAt().isBefore(clock.instant())) {
            return Optional.empty();
        }
        return Optional.of(entry.userId());
    }
}
