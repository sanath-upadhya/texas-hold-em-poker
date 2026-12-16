package com.poker.holdem.table.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.friends.Presence;
import com.poker.holdem.friends.PresenceProperties;
import io.github.sanathupadhya.friends.FriendProperties;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * The table page sends no other requests, so its socket keeps the player's "last seen" fresh:
 * opening it and every message (the 25 s ping) count as using the app.
 */
class TableSocketPresenceTest {

    private final List<UUID> touched = new ArrayList<>();
    private final List<String> sent = new ArrayList<>();

    private final Presence presence = new Presence(null, Clock.systemUTC(),
            new PresenceProperties(null, null), new FriendProperties(null, null, null, null)) {
        @Override
        public void touch(UUID userId) {
            touched.add(userId);
        }
    };

    private final TableSocketHandler handler = new TableSocketHandler(null, null, null, null, presence);

    @Test
    void openingTheSocketAndEachPingTouchTheUser() throws Exception {
        UUID user = UUID.randomUUID();
        WebSocketSession session = session(user);

        handler.afterConnectionEstablished(session);
        assertThat(touched).containsExactly(user);

        handler.handleMessage(session, new TextMessage("{\"type\":\"ping\"}"));
        handler.handleMessage(session, new TextMessage("{\"type\":\"ping\"}"));
        assertThat(touched).containsExactly(user, user, user);
        assertThat(sent).containsExactly("{\"type\":\"pong\"}", "{\"type\":\"pong\"}");
    }

    private WebSocketSession session(UUID user) {
        Map<String, Object> attributes = new HashMap<>(Map.of(TableSocketHandler.USER_ID, user));
        return (WebSocketSession) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {WebSocketSession.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getId" -> "s1";
                    case "getAttributes" -> attributes;
                    case "isOpen" -> true;
                    case "sendMessage" -> {
                        sent.add(((WebSocketMessage<?>) args[0]).getPayload().toString());
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "session s1";
                    default -> null;
                });
    }
}
