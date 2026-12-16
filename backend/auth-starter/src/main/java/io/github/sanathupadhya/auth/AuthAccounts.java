package io.github.sanathupadhya.auth;

import java.util.Collection;
import java.util.Optional;
import org.springframework.security.core.GrantedAuthority;

/** Where the starter finds accounts. The app provides one bean of this. */
public interface AuthAccounts {

    /**
     * The live (not deleted) account with this username or email, ignoring case. Usernames can't
     * contain {@code @}, which tells the two apart.
     */
    Optional<AuthAccount> findByLogin(String login);

    /**
     * Called once per signed-in request with the token's subject: the account's authorities (roles)
     * if it may still use the API, empty if it was deleted, locked or never existed (401). Reading
     * them here, not from the token, means a role change or a lock applies on the next request.
     */
    Optional<Collection<? extends GrantedAuthority>> authoritiesIfActive(String accountId);
}
