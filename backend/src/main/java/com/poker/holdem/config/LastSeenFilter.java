package com.poker.holdem.config;

import com.poker.holdem.friends.Presence;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Every signed-in request marks its player as seen, so friends see them online. */
class LastSeenFilter extends OncePerRequestFilter {

    private final Presence presence;

    LastSeenFilter(Presence presence) {
        this.presence = presence;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
            presence.touch(UUID.fromString(token.getToken().getSubject()));
        }
        chain.doFilter(request, response);
    }
}
