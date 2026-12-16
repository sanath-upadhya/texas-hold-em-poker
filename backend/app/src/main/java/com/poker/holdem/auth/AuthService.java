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
import io.github.sanathupadhya.auth.InvalidCredentialsException;
import io.github.sanathupadhya.auth.NewAccount;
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
    private final SignupProperties props;

    public AuthService(UserRepository users, ChipTransactionRepository transactions, SignupProperties props) {
        this.users = users;
        this.transactions = transactions;
        this.props = props;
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

    /** Where the sign-up form's Terms tick is kept between step 1 and the account ({@code NewAccount.details}). */
    public static final String TERMS_VERSION = "termsVersion";
    public static final String TERMS_ACCEPTED_AT = "termsAcceptedAt";

    /**
     * Creates the account from an already-hashed password with a random avatar and the signup bonus,
     * once auth-starter has verified the email address (its transaction).
     */
    @Transactional
    public UserEntity createAccount(NewAccount account) {
        String username = account.username();
        String email = account.email();
        ensureAvailable(username, email);
        UserEntity user = new UserEntity(username, email, account.passwordHash(),
                Avatar.random(ThreadLocalRandom.current()));
        String termsVersion = account.details().get(TERMS_VERSION);
        String acceptedAt = account.details().get(TERMS_ACCEPTED_AT);
        user.acceptedTerms(termsVersion, acceptedAt == null ? null : Instant.parse(acceptedAt));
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
        return user;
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

    /** Stores a new (already hashed) password after auth-starter verified a reset. */
    @Transactional
    public void changePassword(UUID userId, String passwordHash) {
        UserEntity user = users.findById(userId).orElseThrow(InvalidCredentialsException::new);
        user.setPasswordHash(passwordHash);
        users.saveAndFlush(user);
    }
}
