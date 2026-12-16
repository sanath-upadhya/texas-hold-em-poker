package com.poker.holdem.user;

import com.poker.holdem.auth.AuthService;
import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.auth.AccountRegistry;
import io.github.sanathupadhya.auth.AuthAccount;
import io.github.sanathupadhya.auth.AuthAccounts;
import io.github.sanathupadhya.auth.NewAccount;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * The game's accounts for auth-starter: login by username or email from {@code users}, and on every
 * signed-in request the role from the database (one primary-key lookup), so a role change from
 * {@code scripts/set-role.sh} or the admin console applies at once and deleted or locked accounts
 * get a 401. Sign-up and password reset create accounts and change passwords through
 * {@link AuthService} (signup bonus, avatar, Terms).
 */
@Component
class UserAuthAccounts implements AuthAccounts, AccountRegistry {

    private final UserRepository users;
    private final AuthService authService;

    UserAuthAccounts(UserRepository users, AuthService authService) {
        this.users = users;
        this.authService = authService;
    }

    @Override
    public Optional<AuthAccount> findByLogin(String login) {
        // Usernames can't contain '@', so this tells the two apart.
        Optional<UserEntity> user = login.contains("@")
                ? users.findByEmailIgnoreCase(login)
                : users.findByUsernameIgnoreCase(login);
        return user.map(UserAuthAccounts::account);
    }

    @Override
    public Optional<Collection<? extends GrantedAuthority>> authoritiesIfActive(String accountId) {
        return parse(accountId).flatMap(users::findLiveRole).<Collection<? extends GrantedAuthority>>map(Role::authorities);
    }

    @Override
    public void ensureAvailable(String username, String email) {
        authService.ensureAvailable(username, email);
    }

    @Override
    public AuthAccount create(NewAccount account) {
        return account(authService.createAccount(account));
    }

    @Override
    public Optional<AuthAccount> findById(String accountId) {
        return parse(accountId).flatMap(users::findById).filter(u -> u.getDeletedAt() == null)
                .map(UserAuthAccounts::account);
    }

    @Override
    public void changePassword(String accountId, String passwordHash) {
        authService.changePassword(UUID.fromString(accountId), passwordHash);
    }

    private static AuthAccount account(UserEntity u) {
        return new AuthAccount(u.getId().toString(), u.getUsername(), u.getPasswordHash(), u.getLockedAt() != null);
    }

    private static Optional<UUID> parse(String subject) {
        try {
            return Optional.of(UUID.fromString(subject));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
