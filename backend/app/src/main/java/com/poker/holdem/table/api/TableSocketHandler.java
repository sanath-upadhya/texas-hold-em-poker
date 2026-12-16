package com.poker.holdem.table.api;

import com.poker.holdem.chat.TableChat;
import com.poker.holdem.chat.api.ChatMessageResponse;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.friends.Presence;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.table.LeaseLostException;
import com.poker.holdem.table.TableUnavailableException;
import com.poker.holdem.table.bus.TableBus;
import com.poker.holdem.table.practice.PracticeRoutes;
import io.github.sanathupadhya.webbasics.NotAllowedException;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
import tools.jackson.databind.node.ObjectNode;

/**
 * The table WebSocket ({@code /ws?ticket=...}). One socket per browser tab carries every table
 * the player watches.
 *
 * <p>Client to server, JSON with a {@code type}:
 * <ul>
 *   <li>{@code {"type":"subscribe","tableId":1}} and {@code "unsubscribe"}: start or stop updates
 *   <li>{@code {"type":"act","tableId":1,"commandId":"uuid","action":"RAISE","amount":40}}
 *   <li>{@code {"type":"sitOut","tableId":1}}, {@code "sitIn"}, {@code {"type":"ping"}}
 *   <li>{@code {"type":"chat","tableId":1,"commandId":"uuid","text":"nice hand"}}: table chat, for
 *       players seated there ({@link TableChat})
 * </ul>
 * Server to client:
 * <ul>
 *   <li>{@code {"type":"state","tableId":1,"state":{...},"events":[...]}}: after subscribing and
 *       after every change. {@code state} is a {@link TableStateResponse} for this player and
 *       always complete, so a client that missed messages just uses the latest one.
 *   <li>{@code {"type":"chatHistory","tableId":1,"maxLength":200,"messages":[...]}}: after subscribing
 *       (not at practice tables), the latest chat oldest first ({@link ChatMessageResponse})
 *   <li>{@code {"type":"chat","tableId":1,"message":{...}}}: a new chat message, to everyone watching
 *   <li>{@code {"type":"error","tableId":1,"commandId":"...","message":"..."}}, {@code {"type":"pong"}}
 * </ul>
 * A repeated {@code commandId} (a retry after a dropped connection) is applied only once.
 *
 * <p>Works on any server: commands go through {@link TableGateway} to whichever server runs the
 * table, and that server's changes arrive over the {@link TableBus}, already cut per player.
 */
@Component
public class TableSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TableSocketHandler.class);
    static final String USER_ID = "userId";
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int BUFFER_LIMIT_BYTES = 256 * 1024;
    private static final int REMEMBERED_COMMANDS = 200;

    private final TableGateway gateway;
    private final TableBus bus;
    private final TableChat chat;
    private final UserRepository users;
    private final Presence presence;
    private final JsonMapper json = JsonMapper.builder().build();

    /** Sessions watching each table, and the one bus subscription per table that feeds them. */
    private final Map<Long, Set<Viewer>> viewers = new ConcurrentHashMap<>();
    private final Map<Long, TableBus.Subscription> subscriptions = new ConcurrentHashMap<>();
    private final Map<String, Viewer> bySessionId = new ConcurrentHashMap<>();
    /** Recent command ids per user, so a retried action isn't applied twice. */
    private final Map<UUID, Set<String>> recentCommands = new ConcurrentHashMap<>();

    private record Viewer(WebSocketSession session, UUID userId) {}

    public TableSocketHandler(TableGateway gateway, TableBus bus, TableChat chat, UserRepository users,
                              Presence presence) {
        this.gateway = gateway;
        this.bus = bus;
        this.chat = chat;
        this.users = users;
        this.presence = presence;
    }

    /** Table WebSockets open on this server right now. */
    public int openSockets() {
        return bySessionId.size();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        UUID userId = (UUID) session.getAttributes().get(USER_ID);
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
        bySessionId.put(session.getId(), new Viewer(safe, userId));
        presence.touch(userId);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Viewer viewer = bySessionId.remove(session.getId());
        if (viewer != null) {
            viewers.keySet().forEach(tableId -> stopWatching(viewer, tableId));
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
        if (!type.equals("ping") && users.findLiveRole(viewer.userId()).isEmpty()) {
            // Locked or deleted since the socket opened: nothing more from this account.
            log.info("Table socket closed: user={} reason=account-locked-or-deleted", viewer.userId());
            try {
                session.close(CloseStatus.POLICY_VIOLATION.withReason("Account locked or deleted"));
            } catch (java.io.IOException e) {
                log.debug("Socket close failed: {}", e.toString());
            }
            return;
        }
        // The table page has no other requests to keep "last seen" fresh, so the ping does it.
        presence.touch(viewer.userId());
        long tableId = msg.path("tableId").asLong(-1);
        String commandId = msg.path("commandId").asString("");
        try {
            switch (type) {
                case "ping" -> send(viewer, Map.of("type", "pong"));
                case "subscribe" -> subscribe(viewer, tableId);
                case "unsubscribe" -> stopWatching(viewer, tableId);
                case "act" -> {
                    if (!commandId.isEmpty() && !remember(viewer.userId(), commandId)) {
                        return; // already applied
                    }
                    ActionType action = ActionType.valueOf(msg.path("action").asString(""));
                    gateway.act(tableId, viewer.userId(), action, msg.path("amount").asLong(0));
                }
                case "sitOut" -> gateway.sitOut(tableId, viewer.userId());
                case "sitIn" -> gateway.sitIn(tableId, viewer.userId());
                case "chat" -> {
                    if (!commandId.isEmpty() && !remember(viewer.userId(), commandId)) {
                        return; // already sent
                    }
                    ChatMessageResponse sent = ChatMessageResponse.of(
                            chat.send(tableId, viewer.userId(), msg.path("text").asString("")));
                    bus.publish(tableId, json.writeValueAsString(Map.of("chat", sent)));
                }
                default -> sendError(viewer, tableId, commandId, "Unknown message type: " + type);
            }
        } catch (IllegalActionException | NotAllowedException | NoSuchElementException | IllegalArgumentException
                 | LeaseLostException | TableUnavailableException e) {
            sendError(viewer, tableId, commandId, e.getMessage());
        }
    }

    private void subscribe(Viewer viewer, long tableId) {
        // Listen first, then fetch the state, so no change falls in between.
        viewers.computeIfAbsent(tableId, id -> ConcurrentHashMap.newKeySet()).add(viewer);
        subscriptions.computeIfAbsent(tableId, id -> bus.subscribe(id, payload -> broadcast(id, payload)));
        try {
            TableStateResponse state = gateway.state(tableId, viewer.userId());
            send(viewer, stateMessage(tableId, state, List.of()));
            if (TableChat.hasChat(tableId)) {
                Map<String, Object> history = new LinkedHashMap<>();
                history.put("type", "chatHistory");
                history.put("tableId", tableId);
                history.put("maxLength", chat.properties().maxLength());
                history.put("messages", chat.recent(tableId).stream().map(ChatMessageResponse::of).toList());
                send(viewer, history);
            }
        } catch (RuntimeException e) {
            stopWatching(viewer, tableId);
            throw e;
        }
    }

    private void stopWatching(Viewer viewer, long tableId) {
        Set<Viewer> set = viewers.get(tableId);
        if (set == null) {
            return;
        }
        set.remove(viewer);
        if (set.isEmpty() && viewers.remove(tableId, set)) {
            TableBus.Subscription subscription = subscriptions.remove(tableId);
            if (subscription != null) {
                subscription.close();
            }
        }
    }

    /** A change from the table's server: each watcher gets their own part (or the spectators'). */
    private void broadcast(long tableId, String payload) {
        Set<Viewer> set = viewers.get(tableId);
        if (set == null || set.isEmpty()) {
            return;
        }
        JsonNode root = json.readTree(payload);
        if (root.has("chat")) {
            ObjectNode m = json.createObjectNode();
            m.put("type", "chat");
            m.put("tableId", tableId);
            m.set("message", root.path("chat"));
            String text = m.toString();
            set.forEach(viewer -> sendRaw(viewer, text));
            return;
        }
        for (Viewer viewer : set) {
            JsonNode part = root.path("players").path(viewer.userId().toString());
            if (part.isMissingNode()) {
                if (PracticeRoutes.isPractice(tableId)) {
                    continue; // a practice table is only for its player
                }
                part = root.path("public");
            }
            ObjectNode m = json.createObjectNode();
            m.put("type", "state");
            m.put("tableId", tableId);
            m.set("state", part.path("state"));
            m.set("events", part.path("events"));
            sendRaw(viewer, m.toString());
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
        sendRaw(viewer, json.writeValueAsString(message));
    }

    private void sendRaw(Viewer viewer, String text) {
        if (!viewer.session().isOpen()) {
            return;
        }
        try {
            viewer.session().sendMessage(new TextMessage(text));
        } catch (IOException | IllegalStateException e) {
            log.debug("WebSocket send failed: session={} error={}", viewer.session().getId(), e.toString());
        }
    }

}
