package com.poker.holdem.table.api;

import com.poker.holdem.config.CorsProperties;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

/** Registers the table WebSocket at {@code /ws}; the handshake needs a ticket from {@code POST /api/tables/socket-ticket}. */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
public class TableSocketConfig implements WebSocketConfigurer {

    private final TableSocketHandler handler;
    private final SocketTickets tickets;
    private final CorsProperties cors;

    public TableSocketConfig(TableSocketHandler handler, SocketTickets tickets, CorsProperties cors) {
        this.handler = handler;
        this.tickets = tickets;
        this.cors = cors;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws")
                .addInterceptors(new TicketInterceptor())
                // Same-origin is always allowed; these are the dev servers (e.g. Vite on :5173).
                .setAllowedOrigins(cors.allowedOrigins().toArray(String[]::new));
    }

    private final class TicketInterceptor implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                       WebSocketHandler wsHandler, Map<String, Object> attributes) {
            String ticket = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().getFirst("ticket");
            Optional<UUID> user = tickets.redeem(ticket);
            if (user.isEmpty()) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            attributes.put(TableSocketHandler.USER_ID, user.get());
            return true;
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Exception exception) {}
    }
}
