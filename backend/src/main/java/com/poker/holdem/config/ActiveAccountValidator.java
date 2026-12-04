package com.poker.holdem.config;

import com.poker.holdem.persistence.repository.UserRepository;
import java.util.UUID;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Refuses tokens of accounts that were deleted (or no longer exist), so a device still signed in
 * gets a 401 straight away instead of using the token until it expires. One primary-key lookup
 * per authenticated request.
 */
class ActiveAccountValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error DELETED =
            new OAuth2Error("invalid_token", "This account has been deleted", null);

    private final UserRepository users;

    ActiveAccountValidator(UserRepository users) {
        this.users = users;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            return OAuth2TokenValidatorResult.failure(DELETED);
        }
        return users.existsByIdAndDeletedAtIsNull(userId)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(DELETED);
    }
}
