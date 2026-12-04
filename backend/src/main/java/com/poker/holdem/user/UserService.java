package com.poker.holdem.user;

import com.poker.holdem.auth.InvalidCredentialsException;
import com.poker.holdem.auth.InvalidFieldException;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The logged-in user's own profile. */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    /** BCrypt ignores everything after 72 bytes, so longer passwords are refused. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID userId) {
        return UserResponse.from(find(userId));
    }

    /** Switches to another preset avatar. Throws 400 if {@code avatarKey} isn't one of them. */
    @Transactional
    public UserResponse changeAvatar(UUID userId, String avatarKey) {
        Avatar avatar = parse(avatarKey);
        UserEntity user = find(userId);
        Avatar previous = user.getAvatar();
        user.setAvatar(avatar);
        users.saveAndFlush(user); // flush so the response has the new updatedAt/version
        log.info("Avatar changed: user={} from={} to={}", user.getUsername(), previous, avatar);
        return UserResponse.from(user);
    }

    /**
     * Replaces the password after checking the current one. Field errors (400): {@code
     * currentPassword} if it's wrong, {@code newPassword} if it's too long or the same as before.
     */
    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidFieldException("newPassword", "must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        UserEntity user = find(userId);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            log.info("Password change failed: user={} reason=wrong-current-password", user.getUsername());
            throw new InvalidFieldException("currentPassword", "Current password is incorrect");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new InvalidFieldException("newPassword", "Must be different from your current password");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        users.saveAndFlush(user);
        log.info("Password changed: user={}", user.getUsername());
    }

    private UserEntity find(UUID userId) {
        return users.findById(userId)
                // Valid token but the account no longer exists.
                .orElseThrow(InvalidCredentialsException::new);
    }

    private static Avatar parse(String key) {
        try {
            return Avatar.valueOf(key);
        } catch (IllegalArgumentException e) {
            throw new InvalidFieldException("avatar", "Unknown avatar");
        }
    }
}
