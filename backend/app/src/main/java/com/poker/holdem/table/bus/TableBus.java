package com.poker.holdem.table.bus;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * How servers talk to each other about tables. A player's server sends their commands to the
 * server that runs the table and gets the result back; the table's server publishes every change
 * to all servers, which pass it to their players. Socket tickets live here too, so a ticket from
 * one server works on any other.
 *
 * <p>{@link LocalTableBus} for a single server (and tests), {@link ValkeyTableBus} for several.
 */
public interface TableBus extends AutoCloseable {

    /** Handles requests sent to this server. Called on a thread that may block. */
    void onRequest(Function<BusRequest, BusReply> handler);

    /** Sends a request to server {@code nodeId}; fails if no reply comes within {@code timeout}. */
    CompletableFuture<BusReply> send(String nodeId, BusRequest request, Duration timeout);

    /** Sends a table's change to every server watching it. */
    void publish(long tableId, String payload);

    /** Calls {@code listener} with each change published for the table, until the result is closed. */
    Subscription subscribe(long tableId, Consumer<String> listener);

    /** Stores a one-time socket ticket. */
    void putTicket(String ticket, UUID userId, Duration ttl);

    /** Takes a ticket (it works once): its user, if it exists and hasn't expired. */
    Optional<UUID> takeTicket(String ticket);

    @Override
    void close();

    interface Subscription extends AutoCloseable {
        @Override
        void close();
    }
}
