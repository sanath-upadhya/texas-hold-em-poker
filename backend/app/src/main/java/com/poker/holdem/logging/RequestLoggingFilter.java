package com.poker.holdem.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Writes one line per API request ({@code POST /api/auth/login 401 12ms user=- ip=...}) and gives
 * every request an id. The id is put in the logging context (so every log line written while
 * handling the request carries it), returned in the {@code X-Request-Id} response header and
 * included in 500 error responses, so a user's error report can be matched to the log.
 *
 * <p>Registered inside the Spring Security chain (see {@code SecurityConfig}), right after the
 * security context is loaded, so it sees the logged-in user and requests that security rejects.
 * Health checks are not logged: Docker calls them every 10 seconds.
 */
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private static final Logger log = LoggerFactory.getLogger("holdem.requests");
    /** A client-supplied id is reused only if it's short and harmless to write into a log. */
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = requestId(request);
        MDC.put(MDC_KEY, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);
        long start = System.nanoTime();
        boolean failed = true;
        try {
            chain.doFilter(request, response);
            failed = false;
        } finally {
            long millis = (System.nanoTime() - start) / 1_000_000;
            // An exception escaping the chain becomes a 500 even though the status isn't set yet.
            int status = failed ? 500 : response.getStatus();
            String line = "{} {} {} {}ms user={} ip={}";
            Object[] args = {request.getMethod(), request.getRequestURI(), status, millis,
                    currentUser(), request.getRemoteAddr()};
            if (status >= 500) {
                log.warn(line, args);
            } else {
                log.info(line, args);
            }
            MDC.remove(MDC_KEY);
        }
    }

    private static String requestId(HttpServletRequest request) {
        String incoming = request.getHeader(REQUEST_ID_HEADER);
        if (incoming != null && SAFE_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            String username = jwt.getToken().getClaimAsString("username");
            return username != null ? username : jwt.getName();
        }
        return "-";
    }
}
