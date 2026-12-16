package com.poker.holdem.auth;

import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.config.SignupProperties;
import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.auth.AccountLockedException;
import io.github.sanathupadhya.auth.AuthProperties;
import io.github.sanathupadhya.auth.InvalidCredentialsException;
import io.github.sanathupadhya.auth.SignedIn;
import io.github.sanathupadhya.webbasics.ConflictException;
import io.github.sanathupadhya.webbasics.LogValues;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final ChipTransactionRepository transactions;
    private final TokenService tokens;
    private final SignupProperties props;
    private final AuthProperties auth;

    public AuthService(UserRepository users, ChipTransactionRepository transactions, TokenService tokens,
                       SignupProperties props, AuthProperties auth) {
        this.users = users;
        this.transactions = transactions;
        this.tokens = tokens;
        this.props = props;
        this.auth = auth;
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
     * The login answer for an account auth-starter's {@code LoginService} just signed in: its token
     * plus the account as {@link UserResponse}.
     */
    @Transactional(readOnly = true)
    public AuthResponse signedIn(SignedIn in) {
        UserEntity user = users.findById(UUID.fromString(in.account().id()))
                .orElseThrow(InvalidCredentialsException::new);
        return AuthResponse.bearer(in.accessToken(), in.expiresIn(), UserResponse.from(user));
    }

    /**
     * Sets a new (already hashed) password after a verified reset and logs the user in. Throws 401
     * if the account no longer exists, 403 (password unchanged) if an admin locked it.
     */
    @Transactional
    public AuthResponse resetPassword(UUID userId, String passwordHash) {
        UserEntity user = users.findById(userId).orElseThrow(InvalidCredentialsException::new);
        if (user.getLockedAt() != null) {
            log.info("Password reset refused: user={} reason=locked", user.getUsername());
            throw new AccountLockedException(auth.lockedMessage());
        }
        user.setPasswordHash(passwordHash);
        users.saveAndFlush(user);
        log.info("Password reset: user={}", user.getUsername());
        return authResponse(user);
    }

    private AuthResponse authResponse(UserEntity user) {
        return AuthResponse.bearer(tokens.issue(user), tokens.ttlSeconds(), UserResponse.from(user));
    }
}
