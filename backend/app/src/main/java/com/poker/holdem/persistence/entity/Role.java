package com.poker.holdem.persistence.entity;

import java.util.Arrays;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * What an account may do beyond playing (column {@code users.role}). Every role plays; each one
 * also has everything the roles before it have, so an admin can see analytics too.
 */
public enum Role {
    PLAYER,
    ANALYTICS,
    ADMIN;

    /** Spring Security authorities: {@code ROLE_<name>} for this role and every role below it. */
    public List<GrantedAuthority> authorities() {
        return Arrays.stream(values())
                .filter(r -> r.ordinal() <= ordinal())
                .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r.name()))
                .toList();
    }
}
