package com.poker.holdem.auth;

import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.LoginRequest;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.auth.limit.LoginLimiter;
import com.poker.holdem.config.AuthProperties;
import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.ConflictException;
import io.github.sanathupadhya.webbasics.LogValues;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    /** BCrypt ignores everything after 72 bytes, so longer passwords are refused. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final ChipTransactionRepository transactions;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final AuthProperties props;
    private final LoginLimiter loginLimiter;

    /**
     * Hash compared against when the user doesn't exist, so a login for an unknown user takes as
     * long as one with a wrong password and response times don't reveal which usernames exist.
     */
    private final String dummyHash;

    public AuthService(UserRepository users, ChipTransactionRepository transactions,
                       PasswordEncoder passwordEncoder, TokenService tokens, AuthProperties props,
                       LoginLimiter loginLimiter) {
        this.users = users;
        this.transactions = transactions;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.props = props;
        this.loginLimiter = loginLimiter;
        this.dummyHash = passwordEncoder.encode("timing-equalisation-dummy-password");
    }

    /** Throws 409 if the username or email already belongs to an account. */
    @Transactional(readOnly = true)
    public void ensureAvailable(String username, String email) {
        if (users.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("username", "Username is already taken");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("email", "Email is already registered");
        }
    }

    /**
     * Creates the account from an already-hashed password with a random avatar, grants the signup
     * bonus and logs the user in. Called once the email address has been verified.
     */
    @Transactional
    public AuthResponse createAccount(String username, String email, String passwordHash,
                                      String termsVersion, Instant termsAcceptedAt) {
        ensureAvailable(username, email);
        UserEntity user = new UserEntity(username, email, passwordHash,
                Avatar.random(ThreadLocalRandom.current()));
        user.acceptedTerms(termsVersion, termsAcceptedAt);
        long bonus = props.signupBonusChips();
        if (bonus > 0) {
            user.credit(bonus);
        }
        try {
            // Flush now so a concurrent signup that won the race surfaces here as a 409.
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            log.info("Sign-up lost a race for username={} email={}", username, LogValues.maskEmail(email));
            throw new ConflictException("username", "Username or email is already taken");
        }
        if (bonus > 0) {
            transactions.save(new ChipTransactionEntity(
                    user, ChipTransactionType.BONUS, bonus, user.getChipBalance(), null));
        }
        AppMetrics.signUp();
        log.info("Account created: user={} id={} email={} bonusChips={} avatar={} terms={}",
                user.getUsername(), user.getId(), LogValues.maskEmail(user.getEmail()), bonus, user.getAvatar(),
                termsVersion);
        return authResponse(user);
    }

    /**
     * Logs in by username or email. Too many failures for the account or from {@code ip} answer 429
     * before the password is checked ({@link LoginLimiter}).
     */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request, String ip) {
        String login = request.login().trim();
        // Usernames can't contain '@', so this tells the two apart.
        Optional<UserEntity> user = login.contains("@")
                ? users.findByEmailIgnoreCase(login)
                : users.findByUsernameIgnoreCase(login);
        String limitKey = LoginLimiter.accountKey(user.map(u -> u.getId().toString()).orElse(null), login);
        loginLimiter.check(limitKey, LogValues.loginName(login), ip);

        if (passwordBytes(request.password()) > MAX_PASSWORD_BYTES) {
            log.info("Login failed: login={} reason=password-too-long", LogValues.loginName(login));
            AppMetrics.login("password_too_long");
            loginLimiter.recordFailure(limitKey, ip);
            throw new InvalidCredentialsException();
        }
        if (user.isEmpty()) {
            passwordEncoder.matches(request.password(), dummyHash);
            log.info("Login failed: login={} reason=unknown-user", LogValues.loginName(login));
            AppMetrics.login("unknown_user");
            loginLimiter.recordFailure(limitKey, ip);
            throw new InvalidCredentialsException();
        }
        if (!passwordEncoder.matches(request.password(), user.get().getPasswordHash())) {
            log.info("Login failed: user={} reason=wrong-password", user.get().getUsername());
            AppMetrics.login("wrong_password");
            loginLimiter.recordFailure(limitKey, ip);
            throw new InvalidCredentialsException();
        }
        loginLimiter.recordSuccess(limitKey);
        if (user.get().getLockedAt() != null) {
            log.info("Login refused: user={} reason=locked", user.get().getUsername());
            AppMetrics.login("locked");
            throw new AccountLockedException();
        }
        log.info("Login: user={}", user.get().getUsername());
        AppMetrics.login("success");
        return authResponse(user.get());
    }

    /**
     * Sets a new (already hashed) password after a verified reset and logs the user in. Throws 401
     * if the account no longer exists, 403 (password unchanged) if an admin locked it.
     */
    @Transactional
    public AuthResponse resetPassword(java.util.UUID userId, String passwordHash) {
        UserEntity user = users.findById(userId).orElseThrow(InvalidCredentialsException::new);
        if (user.getLockedAt() != null) {
            log.info("Password reset refused: user={} reason=locked", user.getUsername());
            throw new AccountLockedException();
        }
        user.setPasswordHash(passwordHash);
        users.saveAndFlush(user);
        log.info("Password reset: user={}", user.getUsername());
        return authResponse(user);
    }

    private AuthResponse authResponse(UserEntity user) {
        return AuthResponse.bearer(tokens.issue(user), tokens.ttlSeconds(), UserResponse.from(user));
    }

    static int passwordBytes(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length;
    }
}
