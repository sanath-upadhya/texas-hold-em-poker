package com.poker.holdem.config;

import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.persistence.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Turns a valid token into the signed-in account, with one primary-key lookup per request:
 * <ul>
 *   <li>Tokens of deleted, locked (by an admin) or missing accounts get a 401 straight away
 *       instead of working until they expire.</li>
 *   <li>The account's role comes from the database, not the token, so a role change (from
 *       {@code scripts/set-role.sh}) applies on the next request without logging out.</li>
 * </ul>
 */
class AccountAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository users;

    AccountAuthenticationConverter(UserRepository users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Role role = parse(jwt.getSubject())
                .flatMap(users::findLiveRole)
                .orElseThrow(() -> new InvalidBearerTokenException("This account was deleted or locked"));
        return new JwtAuthenticationToken(jwt, role.authorities());
    }

    private static Optional<UUID> parse(String subject) {
        try {
            return Optional.of(UUID.fromString(subject));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
