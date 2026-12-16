package io.github.sanathupadhya.auth;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Accounts in memory: alice (id a1, alice@example.com, "correct-horse"), plus any added. */
class TestAccounts implements AuthAccounts {

    static final PasswordEncoder ENCODER = PasswordEncoderFactories.createDelegatingPasswordEncoder();

    final Map<String, AuthAccount> byId = new ConcurrentHashMap<>();
    final Map<String, String> emails = new ConcurrentHashMap<>();
    final Map<String, List<GrantedAuthority>> roles = new ConcurrentHashMap<>();

    TestAccounts() {
        add("a1", "alice", "alice@example.com", "correct-horse", false);
    }

    void add(String id, String username, String email, String password, boolean locked) {
        byId.put(id, new AuthAccount(id, username, ENCODER.encode(password), locked));
        emails.put(email.toLowerCase(Locale.ROOT), id);
        roles.put(id, List.of(new SimpleGrantedAuthority("ROLE_PLAYER")));
    }

    void lock(String id) {
        AuthAccount a = byId.get(id);
        byId.put(id, new AuthAccount(a.id(), a.username(), a.passwordHash(), true));
    }

    @Override
    public Optional<AuthAccount> findByLogin(String login) {
        String key = login.toLowerCase(Locale.ROOT);
        if (key.contains("@")) {
            return Optional.ofNullable(emails.get(key)).map(byId::get);
        }
        return byId.values().stream().filter(a -> a.username().equalsIgnoreCase(key)).findFirst();
    }

    @Override
    public Optional<Collection<? extends GrantedAuthority>> authoritiesIfActive(String accountId) {
        AuthAccount a = byId.get(accountId);
        return a == null || a.locked() ? Optional.empty() : Optional.of(roles.get(accountId));
    }
}
