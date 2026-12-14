package com.poker.holdem.auth.dto;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.legal.LegalTerms;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Public view of a user. Never includes the password hash. {@code role} tells the app which staff
 * pages to offer; the server checks it again on every request. {@code appearOffline}: friends see
 * the user as offline. {@code showTableChat}: false when the user turned table chat off.
 * {@code coachHints}: false when the user turned the practice coach off.
 * {@code toursSeen}: the guided tours ({@code user/Tour} ids) the user has finished or closed.
 */
public record UserResponse(UUID id, String username, String email, long chipBalance, Avatar avatar,
                           Instant createdAt, Role role, boolean appearOffline,
                           boolean showTableChat, boolean coachHints, List<String> toursSeen,
                           boolean termsAccepted) {

    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getChipBalance(),
                user.getAvatar(), user.getCreatedAt(), user.getRole(),
                user.getAppearOfflineSince() != null, user.isShowTableChat(), user.isCoachHints(),
                user.getToursSeen(), LegalTerms.isCurrent(user.getTermsVersion()));
    }
}
