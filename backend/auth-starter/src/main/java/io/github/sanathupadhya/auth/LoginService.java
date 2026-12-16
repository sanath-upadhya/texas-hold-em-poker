package io.github.sanathupadhya.auth;

import io.github.sanathupadhya.auth.limit.LoginLimiter;
import io.github.sanathupadhya.webbasics.LogValues;
import io.github.sanathupadhya.webbasics.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Login by username or email. Too many failures for the account or from the address answer 429
 * before the password is checked ({@link LoginLimiter}); a wrong password, an unknown user and a
 * password over 72 bytes all answer the same 401; a locked account with the right password gets 403.
 * Every attempt publishes a {@link LoginAttemptEvent}.
 */
public class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    /** BCrypt ignores everything after 72 bytes, so longer passwords are refused. */
    public static final int MAX_PASSWORD_BYTES = 72;

    private final AuthAccounts accounts;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokens tokens;
    private final LoginLimiter limiter;
    private final ApplicationEventPublisher events;
    private final AuthProperties props;

    /**
     * Hash compared against when the user doesn't exist, so a login for an unknown user takes as
     * long as one with a wrong password and response times don't reveal which usernames exist.
     */
    private final String dummyHash;

    public LoginService(AuthAccounts accounts, PasswordEncoder passwordEncoder, AccessTokens tokens,
                        LoginLimiter limiter, ApplicationEventPublisher events, AuthProperties props) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.limiter = limiter;
        this.events = events;
        this.props = props;
        this.dummyHash = passwordEncoder.encode("timing-equalisation-dummy-password");
    }

    /**
     * @throws TooManyRequestsException after too many failures (429, {@code retryAfterSeconds})
     * @throws InvalidCredentialsException wrong login or password (401)
     * @throws AccountLockedException right password, locked account (403)
     */
    public SignedIn login(String rawLogin, String password, String ip) {
        String login = rawLogin.trim();
        Optional<AuthAccount> account = accounts.findByLogin(login);
        String accountId = account.map(AuthAccount::id).orElse(null);
        String limitKey = LoginLimiter.accountKey(accountId, login);
        try {
            limiter.check(limitKey, LogValues.loginName(login), ip);
        } catch (TooManyRequestsException e) {
            publish(accountId, LoginOutcome.RATE_LIMITED, ip);
            throw e;
        }

        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            log.info("Login failed: login={} reason=password-too-long", LogValues.loginName(login));
            throw failed(accountId, limitKey, LoginOutcome.PASSWORD_TOO_LONG, ip);
        }
        if (account.isEmpty()) {
            passwordEncoder.matches(password, dummyHash);
            log.info("Login failed: login={} reason=unknown-user", LogValues.loginName(login));
            throw failed(null, limitKey, LoginOutcome.UNKNOWN_USER, ip);
        }
        AuthAccount found = account.get();
        if (!passwordEncoder.matches(password, found.passwordHash())) {
            log.info("Login failed: user={} reason=wrong-password", found.username());
            throw failed(accountId, limitKey, LoginOutcome.WRONG_PASSWORD, ip);
        }
        limiter.recordSuccess(limitKey);
        if (found.locked()) {
            log.info("Login refused: user={} reason=locked", found.username());
            publish(accountId, LoginOutcome.LOCKED, ip);
            throw new AccountLockedException(props.lockedMessage());
        }
        log.info("Login: user={}", found.username());
        publish(accountId, LoginOutcome.SUCCESS, ip);
        return new SignedIn(found, tokens.issue(found.id(), found.username()), tokens.ttlSeconds());
    }

    private InvalidCredentialsException failed(String accountId, String limitKey, LoginOutcome outcome, String ip) {
        publish(accountId, outcome, ip);
        limiter.recordFailure(limitKey, ip);
        return new InvalidCredentialsException();
    }

    private void publish(String accountId, LoginOutcome outcome, String ip) {
        events.publishEvent(new LoginAttemptEvent(accountId, outcome, ip));
    }
}
