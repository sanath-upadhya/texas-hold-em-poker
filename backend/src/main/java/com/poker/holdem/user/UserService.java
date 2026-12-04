package com.poker.holdem.user;

import com.poker.holdem.auth.InvalidCredentialsException;
import com.poker.holdem.auth.InvalidFieldException;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The logged-in user's own profile. */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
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
