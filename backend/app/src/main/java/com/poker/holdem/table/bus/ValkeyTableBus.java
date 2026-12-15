package com.poker.holdem.table.bus;

import com.poker.holdem.metrics.AppMetrics;
import io.lettuce.core.RedisClient;
import io.lettuce.core.SetArgs;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The bus over Valkey pub/sub, for several servers.
 *
 * <ul>
 *   <li>{@code holdem:node:<nodeId>}: requests to that server and replies to its requests
 *       ({@code {"request": ...}} or {@code {"reply": ...}})
 *   <li>{@code holdem:table:<id>}: every change of a table, from the server that runs it
 *   <li>{@code holdem:ticket:<ticket>}: socket tickets (user id, with an expiry)
 * </ul>
 * Pub/sub delivers to whoever listens at that moment and keeps nothing: a server that misses a
 * change shows it with the next one, since every change carries the full table state. Postgres
 * stays the only record of chips and hands.
 */
public class ValkeyTableBus implements TableBus {

    private static final Logger log = LoggerFactory.getLogger(ValkeyTableBus.class);
    private static final String NODE = "holdem:node:";
    private static final String TABLE = "holdem:table:";
    private static final String TICKET = "holdem:ticket:";

    private final String nodeId;
    private final RedisClient client;
    private final StatefulRedisConnection<String, String> commands;
    private final StatefulRedisPubSubConnection<String, String> pubSub;
    private final JsonMapper json = JsonMapper.builder().build();
    /** Lettuce calls listeners on its I/O threads, which must not block: work goes here. */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, CompletableFuture<BusReply>> pending = new ConcurrentHashMap<>();
    private final Map<Long, Set<Consumer<String>>> listeners = new ConcurrentHashMap<>();
    private volatile Function<BusRequest, BusReply> handler;

    public ValkeyTableBus(String url, String nodeId) {
        this.nodeId = nodeId;
        this.client = RedisClient.create(url);
        this.commands = client.connect();
        this.pubSub = client.connectPubSub();
        pubSub.addListener(new RedisPubSubAdapter<>() {
            @Override
            public void message(String channel, String message) {
                received(channel, message);
            }
        });
        pubSub.sync().subscribe(NODE + nodeId);
        log.info("Table bus connected: kind=valkey node={}", nodeId);
    }

    public String nodeId() {
        return nodeId;
    }

    @Override
    public void onRequest(Function<BusRequest, BusReply> handler) {
        this.handler = handler;
    }

    @Override
    public CompletableFuture<BusReply> send(String to, BusRequest request, Duration timeout) {
        CompletableFuture<BusReply> reply = new CompletableFuture<BusReply>()
                .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS);
        pending.put(request.id(), reply);
        reply.whenComplete((r, e) -> pending.remove(request.id()));
        ObjectNode message = json.createObjectNode();
        message.set("request", json.valueToTree(request));
        commands.async().publish(NODE + to, message.toString()).whenComplete((receivers, e) -> {
            if (e != null) {
                reply.completeExceptionally(e);
            } else if (receivers == 0) {
                reply.completeExceptionally(new IllegalStateException("Server " + to + " is not listening"));
            }
        });
        return reply;
    }

    @Override
    public void publish(long tableId, String payload) {
        commands.async().publish(TABLE + tableId, payload);
    }

    @Override
    public Subscription subscribe(long tableId, Consumer<String> listener) {
        Set<Consumer<String>> set = listeners.computeIfAbsent(tableId, id -> {
            pubSub.async().subscribe(TABLE + id);
            return new CopyOnWriteArraySet<>();
        });
        set.add(listener);
        return () -> {
            set.remove(listener);
            if (set.isEmpty() && listeners.remove(tableId, set)) {
                pubSub.async().unsubscribe(TABLE + tableId);
            }
        };
    }

    @Override
    public void putTicket(String ticket, UUID userId, Duration ttl) {
        commands.sync().set(TICKET + ticket, userId.toString(), SetArgs.Builder.px(ttl.toMillis()));
    }

    @Override
    public Optional<UUID> takeTicket(String ticket) {
        String user = commands.sync().getdel(TICKET + ticket);
        return Optional.ofNullable(user).map(UUID::fromString);
    }

    private void received(String channel, String message) {
        if (channel.startsWith(TABLE)) {
            long tableId = Long.parseLong(channel.substring(TABLE.length()));
            Set<Consumer<String>> set = listeners.get(tableId);
            if (set != null) {
                // In order, one table at a time per message: listeners only write to sockets.
                set.forEach(l -> {
                    try {
                        l.accept(message);
                    } catch (RuntimeException e) {
                        log.warn("Table update listener failed: table={} error={}", tableId, e.toString());
                        AppMetrics.busError("listener");
                    }
                });
            }
            return;
        }
        JsonNode node;
        try {
            node = json.readTree(message);
        } catch (RuntimeException e) {
            log.warn("Bad bus message: channel={} error={}", channel, e.toString());
            AppMetrics.busError("message");
            return;
        }
        if (node.has("reply")) {
            BusReply reply = json.treeToValue(node.get("reply"), BusReply.class);
            CompletableFuture<BusReply> waiting = pending.get(reply.id());
            if (waiting != null) {
                waiting.complete(reply);
            }
        } else if (node.has("request")) {
            BusRequest request = json.treeToValue(node.get("request"), BusRequest.class);
            executor.execute(() -> answer(request));
        }
    }

    private void answer(BusRequest request) {
        Function<BusRequest, BusReply> h = handler;
        BusReply reply;
        if (h == null) {
            reply = BusReply.failed(request.id(), BusReply.Error.MOVED, "Server is starting");
        } else {
            try {
                reply = h.apply(request);
            } catch (RuntimeException e) {
                // Always answer: without a reply the sender waits out its whole timeout.
                log.warn("Bus request failed: table={} op={} error={}", request.tableId(), request.op(), e.toString());
                AppMetrics.busError("request");
                reply = BusReply.failed(request.id(), BusReply.Error.MOVED, "Request failed on its server");
            }
        }
        ObjectNode message = json.createObjectNode();
        message.set("reply", json.valueToTree(reply));
        commands.async().publish(NODE + request.from(), message.toString());
    }

    @Override
    public void close() {
        executor.shutdownNow();
        pubSub.close();
        commands.close();
        client.shutdown();
    }
}
