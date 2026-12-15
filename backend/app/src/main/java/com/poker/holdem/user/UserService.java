package com.poker.holdem.user;

import com.poker.holdem.auth.InvalidCredentialsException;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.chat.ChatMutes;
import com.poker.holdem.coach.PracticeHandHistory;
import com.poker.holdem.friends.Friends;
import com.poker.holdem.invites.Invites;
import com.poker.holdem.legal.LegalTerms;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.PasswordResetRepository;
import com.poker.holdem.persistence.repository.TableSeatRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.ConflictException;
import io.github.sanathupadhya.webbasics.InvalidFieldException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.NoSuchElementException;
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
    private final TableSeatRepository seats;
    private final PasswordResetRepository passwordResets;
    private final Friends friends;
    private final ChatMutes chatMutes;
    private final PracticeHandHistory practiceHands;
    private final Invites invites;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public UserService(UserRepository users, TableSeatRepository seats,
                       PasswordResetRepository passwordResets, PasswordEncoder passwordEncoder, Clock clock,
                       Friends friends, ChatMutes chatMutes, Invites invites,
                       PracticeHandHistory practiceHands) {
        this.users = users;
        this.seats = seats;
        this.passwordResets = passwordResets;
        this.friends = friends;
        this.chatMutes = chatMutes;
        this.practiceHands = practiceHands;
        this.invites = invites;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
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

    /** Appear offline to friends, or show them the real status again. */
    @Transactional
    public UserResponse setAppearOffline(UUID userId, boolean appearOffline) {
        UserEntity user = find(userId);
        boolean was = user.getAppearOfflineSince() != null;
        user.setAppearOffline(appearOffline, clock.instant());
        users.saveAndFlush(user);
        if (was != appearOffline) {
            log.info("Appear offline changed: user={} appearOffline={}", user.getUsername(), appearOffline);
        }
        return UserResponse.from(user);
    }

    /**
     * Remembers that the user finished or closed a guided tour, so the app doesn't start it by
     * itself again. 404 for an unknown tour id; marking one twice is fine.
     */
    @Transactional
    public UserResponse markTourSeen(UUID userId, String tourId) {
        Tour tour = Tour.fromId(tourId).orElseThrow(() -> new NoSuchElementException("No such tour."));
        String username = find(userId).getUsername();
        if (users.markTourSeen(userId, tour.id()) > 0) {
            log.info("Tour seen: user={} tour={}", username, tour.id());
        }
        return UserResponse.from(find(userId));
    }

    /**
     * Records that the user agreed to the current Terms and Privacy policy (the app's "Please
     * accept" dialog, for accounts that haven't agreed to this version). Doing it twice is fine.
     */
    @Transactional
    public UserResponse acceptTerms(UUID userId) {
        String username = find(userId).getUsername();
        if (users.acceptTerms(userId, LegalTerms.VERSION, clock.instant()) > 0) {
            log.info("Terms accepted: user={} version={}", username, LegalTerms.VERSION);
        }
        return UserResponse.from(find(userId));
    }

    /** Shows or hides table chat for the user. */
    @Transactional
    public UserResponse setShowTableChat(UUID userId, boolean show) {
        UserEntity user = find(userId);
        boolean was = user.isShowTableChat();
        user.setShowTableChat(show);
        users.saveAndFlush(user);
        if (was != show) {
            log.info("Table chat setting changed: user={} showTableChat={}", user.getUsername(), show);
        }
        return UserResponse.from(user);
    }

    /** Turns the practice coach (hints at practice tables) on or off for the user. */
    @Transactional
    public UserResponse setCoachHints(UUID userId, boolean on) {
        UserEntity user = find(userId);
        boolean was = user.isCoachHints();
        user.setCoachHints(on);
        users.saveAndFlush(user);
        if (was != on) {
            log.info("Coach setting changed: user={} coachHints={}", user.getUsername(), on);
        }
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

    /**
     * Deletes the account after checking the password. The row stays (hands and chip history
     * refer to it) but is anonymised: placeholder username and email (so both can be used to sign
     * up again), a password nobody knows, no chips. Its tokens stop working (AccountAuthenticationConverter).
     *
     * <p>Errors: 400 on {@code password} if it's wrong; 409 on {@code seat} while the user has a
     * seat at a table (leaving first returns the stack and never folds anyone out of a hand).
     */
    @Transactional
    public void deleteAccount(UUID userId, String password) {
        UserEntity user = find(userId);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            log.info("Account deletion failed: user={} reason=wrong-password", user.getUsername());
            throw new InvalidFieldException("password", "Password is incorrect");
        }
        if (!seats.findByUserId(userId).isEmpty()) {
            log.info("Account deletion refused: user={} reason=seated", user.getUsername());
            throw new ConflictException("seat", "Leave your table first, then delete your account.");
        }
        erase(user);
    }

    /**
     * Anonymises the account and forgets its friends, mutes, password resets and practice hands (account deletion,
     * by the player or an admin). A stack still at a table is forfeited when it's stood up.
     */
    @Transactional
    public void erase(UserEntity user) {
        UUID userId = user.getId();
        String username = user.getUsername();
        long chips = user.getChipBalance();
        String tag = userId.toString().replace("-", "");
        user.anonymise("deleted-" + tag.substring(0, 24), "deleted-" + tag + "@deleted.invalid",
                passwordEncoder.encode(UUID.randomUUID().toString()), clock.instant());
        users.saveAndFlush(user);
        passwordResets.deleteByUserId(userId);
        friends.forgetUser(userId);
        invites.forgetUser(userId);
        chatMutes.forgetUser(userId);
        practiceHands.forgetUser(userId);
        log.info("Account deleted: user={} id={} chipsForfeited={}", username, userId, chips);
    }

    private UserEntity find(UUID userId) {
        return users.findById(userId)
                .filter(u -> u.getDeletedAt() == null)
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
