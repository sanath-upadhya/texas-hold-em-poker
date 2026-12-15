package io.github.sanathupadhya.webbasics;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings under {@code web-basics.*}. */
@ConfigurationProperties("web-basics")
public class WebBasicsProperties {

    private final RequestLog requestLog = new RequestLog();

    public RequestLog getRequestLog() {
        return requestLog;
    }

    public static class RequestLog {

        /** Write one line per request and give every request an id. */
        private boolean enabled = true;

        /** The logger the lines are written to. */
        private String loggerName = "requests";

        /**
         * True when the app adds the {@link RequestLoggingFilter} bean to its Spring Security chain
         * itself; false registers it as a servlet filter ahead of everything else.
         */
        private boolean securityChain = false;

        /** Requests whose path starts with one of these are not logged. */
        private List<String> skipPaths = List.of("/actuator/health");

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getLoggerName() {
            return loggerName;
        }

        public void setLoggerName(String loggerName) {
            this.loggerName = loggerName;
        }

        public boolean isSecurityChain() {
            return securityChain;
        }

        public void setSecurityChain(boolean securityChain) {
            this.securityChain = securityChain;
        }

        public List<String> getSkipPaths() {
            return skipPaths;
        }

        public void setSkipPaths(List<String> skipPaths) {
            this.skipPaths = skipPaths;
        }
    }
}
