package com.poker.holdem.auth;

import com.poker.holdem.persistence.entity.UserEntity;
import io.github.sanathupadhya.auth.AccessTokens;
import org.springframework.stereotype.Service;

/** Access tokens for the game's accounts, from auth-starter's {@link AccessTokens}. */
@Service
public class TokenService {

    private final AccessTokens tokens;

    public TokenService(AccessTokens tokens) {
        this.tokens = tokens;
    }

    public String issue(UserEntity user) {
        return tokens.issue(user.getId().toString(), user.getUsername());
    }

    public long ttlSeconds() {
        return tokens.ttlSeconds();
    }
}
