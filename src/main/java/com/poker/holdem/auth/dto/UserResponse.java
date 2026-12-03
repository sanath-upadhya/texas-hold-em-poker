package com.poker.holdem.auth.dto;

import com.poker.holdem.persistence.entity.UserEntity;
import java.util.UUID;

/** Public view of a user. Never includes the password hash. */
public record UserResponse(UUID id, String username, String email, long chipBalance) {

    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getChipBalance());
    }
}
