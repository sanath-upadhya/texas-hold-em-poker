package com.poker.holdem.auth;

import com.poker.holdem.auth.dto.AuthResponse;
import com.poker.holdem.auth.dto.LoginRequest;
import com.poker.holdem.auth.dto.RegisterRequest;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.config.AuthProperties;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    /** BCrypt ignores everything after 72 bytes, so longer passwords are refused. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final ChipTransactionRepository transactions;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final AuthProperties props;

    /**
     * Hash compared against when the user doesn't exist, so a login for an unknown user takes as
     * long as one with a wrong password and response times don't reveal which usernames exist.
     */
    private final String dummyHash;

    public AuthService(UserRepository users, ChipTransactionRepository transactions,
                       PasswordEncoder passwordEncoder, TokenService tokens, AuthProperties props) {
        this.users = users;
        this.transactions = transactions;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.props = props;
        this.dummyHash = passwordEncoder.encode("timing-equalisation-dummy-password");
    }

    /** Creates the account, grants the signup bonus and logs the user in. */
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (passwordBytes(request.password()) > MAX_PASSWORD_BYTES) {
            throw new InvalidFieldException("password", "must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        if (users.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("username", "Username is already taken");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("email", "Email is already registered");
        }

        UserEntity user = new UserEntity(username, email, passwordEncoder.encode(request.password()));
        long bonus = props.signupBonusChips();
        if (bonus > 0) {
            user.credit(bonus);
        }
        try {
            // Flush now so a concurrent signup that won the race surfaces here as a 409.
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("username", "Username or email is already taken");
        }
        if (bonus > 0) {
            transactions.save(new ChipTransactionEntity(
                    user, ChipTransactionType.BONUS, bonus, user.getChipBalance(), null));
        }
        return authResponse(user);
    }

    /** Logs in by username or email. */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String login = request.login().trim();
        if (passwordBytes(request.password()) > MAX_PASSWORD_BYTES) {
            throw new InvalidCredentialsException();
        }
        // Usernames can't contain '@', so this tells the two apart.
        Optional<UserEntity> user = login.contains("@")
                ? users.findByEmailIgnoreCase(login)
                : users.findByUsernameIgnoreCase(login);

        if (user.isEmpty()) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw new InvalidCredentialsException();
        }
        if (!passwordEncoder.matches(request.password(), user.get().getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        return authResponse(user.get());
    }

    private AuthResponse authResponse(UserEntity user) {
        return AuthResponse.bearer(tokens.issue(user), tokens.ttlSeconds(), UserResponse.from(user));
    }

    private static int passwordBytes(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length;
    }
}
