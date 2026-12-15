package com.poker.holdem.table.bus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

/** The bus for a single server: everything stays in this process. */
public class LocalTableBus implements TableBus {

    private record Ticket(UUID userId, Instant expiresAt) {}

    private final String nodeId;
    private final Clock clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<Long, Set<Consumer<String>>> listeners = new ConcurrentHashMap<>();
    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();
    private volatile Function<BusRequest, BusReply> handler;

    public LocalTableBus(String nodeId, Clock clock) {
        this.nodeId = nodeId;
        this.clock = clock;
    }

    @Override
    public void onRequest(Function<BusRequest, BusReply> handler) {
        this.handler = handler;
    }

    @Override
    public CompletableFuture<BusReply> send(String to, BusRequest request, Duration timeout) {
        Function<BusRequest, BusReply> h = handler;
        if (!nodeId.equals(to) || h == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("No server " + to + " on this bus"));
        }
        return CompletableFuture.supplyAsync(() -> h.apply(request), executor);
    }

    @Override
    public void publish(long tableId, String payload) {
        listeners.getOrDefault(tableId, Set.of()).forEach(l -> l.accept(payload));
    }

    @Override
    public Subscription subscribe(long tableId, Consumer<String> listener) {
        listeners.computeIfAbsent(tableId, id -> new CopyOnWriteArraySet<>()).add(listener);
        return () -> listeners.getOrDefault(tableId, Set.of()).remove(listener);
    }

    @Override
    public void putTicket(String ticket, UUID userId, Duration ttl) {
        Instant now = clock.instant();
        tickets.values().removeIf(t -> t.expiresAt().isBefore(now));
        tickets.put(ticket, new Ticket(userId, now.plus(ttl)));
    }

    @Override
    public Optional<UUID> takeTicket(String ticket) {
        Ticket t = tickets.remove(ticket);
        return t == null || t.expiresAt().isBefore(clock.instant()) ? Optional.empty() : Optional.of(t.userId());
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
