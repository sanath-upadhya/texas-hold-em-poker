package io.github.sanathupadhya.webbasics;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Writes one line per API request ({@code POST /api/auth/login 401 12ms user=- ip=...}) and gives
 * every request an id. The id is put in the logging context (so every log line written while
 * handling the request carries it), returned in the {@code X-Request-Id} response header and
 * included in 500 error responses, so a user's error report can be matched to the log.
 *
 * <p>Who made the request comes from a {@link RequestUserResolver} bean ("-" without one). To see
 * the signed-in user and the requests that Spring Security rejects, set
 * {@code web-basics.request-log.security-chain=true} and add this filter to the security chain
 * right after the security context is loaded; otherwise it runs as an ordinary servlet filter
 * ahead of everything else. Paths starting with one of {@code web-basics.request-log.skip-paths}
 * (default {@code /actuator/health}, which Docker calls every 10 seconds) are not logged.
 */
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private final Logger log;
    private final RequestUserResolver users;
    private final List<String> skipPaths;
    /** A client-supplied id is reused only if it's short and harmless to write into a log. */
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    public RequestLoggingFilter(String loggerName, RequestUserResolver users, List<String> skipPaths) {
        this.log = LoggerFactory.getLogger(loggerName);
        this.users = users;
        this.skipPaths = List.copyOf(skipPaths);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return skipPaths.stream().anyMatch(uri::startsWith);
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
                    currentUser(request), request.getRemoteAddr()};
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

    private String currentUser(HttpServletRequest request) {
        try {
            String user = users.currentUser(request);
            return user == null || user.isBlank() ? "-" : user;
        } catch (RuntimeException e) {
            return "-";
        }
    }
}
