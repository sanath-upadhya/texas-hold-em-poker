package com.poker.holdem.table.api;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.table.TableActor;
import com.poker.holdem.table.LeaseLostException;
import com.poker.holdem.table.TableService;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The table WebSocket ({@code /ws?ticket=...}). One socket per browser tab carries every table
 * the player watches.
 *
 * <p>Client to server, JSON with a {@code type}:
 * <ul>
 *   <li>{@code {"type":"subscribe","tableId":1}} and {@code "unsubscribe"}: start or stop updates
 *   <li>{@code {"type":"act","tableId":1,"commandId":"uuid","action":"RAISE","amount":40}}
 *   <li>{@code {"type":"sitOut","tableId":1}}, {@code "sitIn"}, {@code {"type":"ping"}}
 * </ul>
 * Server to client:
 * <ul>
 *   <li>{@code {"type":"state","tableId":1,"state":{...},"events":[...]}}: after subscribing and
 *       after every change. {@code state} is a {@link TableStateResponse} for this player and
 *       always complete, so a client that missed messages just uses the latest one.
 *   <li>{@code {"type":"error","tableId":1,"commandId":"...","message":"..."}}, {@code {"type":"pong"}}
 * </ul>
 * A repeated {@code commandId} (a retry after a dropped connection) is applied only once.
 */
@Component
public class TableSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TableSocketHandler.class);
    static final String USER_ID = "userId";
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int BUFFER_LIMIT_BYTES = 256 * 1024;
    private static final int REMEMBERED_COMMANDS = 200;

    private final TableService tables;
    private final TableResponses responses;
    private final JsonMapper json = JsonMapper.builder().build();

    /** Sessions watching each table, and the one listener per table that feeds them. */
    private final Map<Long, Set<Viewer>> viewers = new ConcurrentHashMap<>();
    private final Map<Long, Consumer<TableActor.Update>> tableListeners = new ConcurrentHashMap<>();
    private final Map<String, Viewer> bySessionId = new ConcurrentHashMap<>();
    /** Recent command ids per user, so a retried action isn't applied twice. */
    private final Map<UUID, Set<String>> recentCommands = new ConcurrentHashMap<>();

    private record Viewer(WebSocketSession session, UUID userId) {}

    public TableSocketHandler(TableService tables, TableResponses responses) {
        this.tables = tables;
        this.responses = responses;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        UUID userId = (UUID) session.getAttributes().get(USER_ID);
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
        bySessionId.put(session.getId(), new Viewer(safe, userId));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Viewer viewer = bySessionId.remove(session.getId());
        if (viewer != null) {
            viewers.values().forEach(set -> set.remove(viewer));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Viewer viewer = bySessionId.get(session.getId());
        if (viewer == null) {
            return;
        }
        JsonNode msg;
        try {
            msg = json.readTree(message.getPayload());
        } catch (RuntimeException e) {
            send(viewer, Map.of("type", "error", "message", "Not valid JSON"));
            return;
        }
        String type = msg.path("type").asString("");
        long tableId = msg.path("tableId").asLong(-1);
        String commandId = msg.path("commandId").asString("");
        try {
            switch (type) {
                case "ping" -> send(viewer, Map.of("type", "pong"));
                case "subscribe" -> subscribe(viewer, tableId);
                case "unsubscribe" -> {
                    Set<Viewer> set = viewers.get(tableId);
                    if (set != null) {
                        set.remove(viewer);
                    }
                }
                case "act" -> {
                    if (!commandId.isEmpty() && !remember(viewer.userId(), commandId)) {
                        return; // already applied
                    }
                    ActionType action = ActionType.valueOf(msg.path("action").asString(""));
                    tables.act(tableId, viewer.userId(), action, msg.path("amount").asLong(0));
                }
                case "sitOut" -> tables.sitOut(tableId, viewer.userId());
                case "sitIn" -> tables.sitIn(tableId, viewer.userId());
                default -> sendError(viewer, tableId, commandId, "Unknown message type: " + type);
            }
        } catch (IllegalActionException | NoSuchElementException | IllegalArgumentException | LeaseLostException e) {
            sendError(viewer, tableId, commandId, e.getMessage());
        }
    }

    private void subscribe(Viewer viewer, long tableId) {
        tables.info(tableId); // throws if the table isn't running
        tableListeners.computeIfAbsent(tableId, id -> {
            Consumer<TableActor.Update> listener = update -> broadcast(update);
            tables.subscribe(id, listener);
            return listener;
        });
        viewers.computeIfAbsent(tableId, id -> ConcurrentHashMap.newKeySet()).add(viewer);
        String me = viewer.userId().toString();
        send(viewer, stateMessage(tableId, responses.state(tableId, tables.view(tableId, viewer.userId()), me, tables.turnClock(tableId)), List.of()));
    }

    /** Runs on the table's thread: sends each watcher their own view and the events they may see. */
    private void broadcast(TableActor.Update update) {
        Set<Viewer> set = viewers.get(update.tableId());
        if (set == null || set.isEmpty()) {
            return;
        }
        for (Viewer viewer : set) {
            String me = viewer.userId().toString();
            var view = update.viewFor(me);
            int mySeat = view.seats().stream().filter(s -> s.playerId().equals(me))
                    .mapToInt(s -> s.seat()).findFirst().orElse(-1);
            List<Map<String, Object>> events = update.events().stream()
                    .filter(e -> TableResponses.visibleTo(e, mySeat))
                    .map(TableResponses::event)
                    .toList();
            send(viewer, stateMessage(update.tableId(), responses.state(update.tableId(), view, me, update.clock()), events));
        }
    }

    private static Map<String, Object> stateMessage(long tableId, TableStateResponse state, List<Map<String, Object>> events) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "state");
        m.put("tableId", tableId);
        m.put("state", state);
        m.put("events", events);
        return m;
    }

    private boolean remember(UUID userId, String commandId) {
        Set<String> recent = recentCommands.computeIfAbsent(userId, id -> java.util.Collections.newSetFromMap(
                new LinkedHashMap<>() {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                        return size() > REMEMBERED_COMMANDS;
                    }
                }));
        synchronized (recent) {
            return recent.add(commandId);
        }
    }

    private void sendError(Viewer viewer, long tableId, String commandId, String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "error");
        m.put("tableId", tableId);
        m.put("commandId", commandId);
        m.put("message", text == null ? "Not allowed" : text);
        send(viewer, m);
    }

    private void send(Viewer viewer, Object message) {
        if (!viewer.session().isOpen()) {
            return;
        }
        try {
            viewer.session().sendMessage(new TextMessage(json.writeValueAsString(message)));
        } catch (IOException | IllegalStateException e) {
            log.debug("WebSocket send failed: session={} error={}", viewer.session().getId(), e.toString());
        }
    }

}
