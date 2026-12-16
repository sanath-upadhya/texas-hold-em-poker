package io.github.sanathupadhya.auth.limit;

import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Limits failed logins per account and per address ({@code auth.login-limit}, {@link AuthProperties.LoginLimit}). Unknown
 * accounts are counted by the name typed, so the answer is the same whether an account exists.
 * If the counter can't be reached (Valkey down), logins are let through rather than refused.
 */
public class LoginLimiter {

    private static final Logger log = LoggerFactory.getLogger(LoginLimiter.class);

    private final FailureCounter counter;
    private final AuthProperties.LoginLimit props;

    public LoginLimiter(FailureCounter counter, AuthProperties.LoginLimit props) {
        this.counter = counter;
        this.props = props;
    }

    /** The account key: its id when it exists, else the login name typed. */
    public static String accountKey(String accountId, String login) {
        return accountId != null ? "account:" + accountId : "login:" + login.toLowerCase(Locale.ROOT);
    }

    /** Throws 429 if this account or address has used up its failures in the current window. */
    public void check(String accountKey, String logName, String ip) {
        if (!props.enabled()) {
            return;
        }
        Duration wait = Duration.ZERO;
        String reason = null;
        FailureCounter.Count account = count(accountKey);
        if (account.failures() >= props.accountFailures()) {
            wait = account.remaining();
            reason = "account";
        }
        FailureCounter.Count address = count(ipKey(ip));
        if (address.failures() >= props.ipFailures() && address.remaining().compareTo(wait) > 0) {
            wait = address.remaining();
            reason = "ip";
        }
        if (reason != null) {
            long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
            log.info("Login refused: login={} ip={} reason=too-many-failures-{} retryAfterSeconds={}",
                    logName, ip, reason, seconds);
            throw new TooManyRequestsException(message(seconds), seconds);
        }
    }

    public void recordFailure(String accountKey, String ip) {
        if (!props.enabled()) {
            return;
        }
        try {
            counter.increment(accountKey, props.window());
            counter.increment(ipKey(ip), props.window());
        } catch (RuntimeException e) {
            log.warn("Login failure not counted: error={}", e.toString());
        }
    }

    /** A successful login clears the account's count (not the address's). */
    public void recordSuccess(String accountKey) {
        if (!props.enabled()) {
            return;
        }
        try {
            counter.reset(accountKey);
        } catch (RuntimeException e) {
            log.warn("Login failures not cleared: error={}", e.toString());
        }
    }

    private FailureCounter.Count count(String key) {
        try {
            return counter.get(key);
        } catch (RuntimeException e) {
            log.warn("Login limit not checked: error={}", e.toString());
            return FailureCounter.Count.NONE;
        }
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    static String message(long seconds) {
        long minutes = (seconds + 59) / 60;
        String wait = seconds < 60 ? "a minute" : minutes == 1 ? "1 minute" : minutes + " minutes";
        return "Too many failed sign-in attempts. Try again in " + wait + ".";
    }
}
