package io.github.sanathupadhya.auth;

import java.util.Map;

/**
 * An account to create after a verified sign-up.
 *
 * @param details what the app kept with the sign-up at step 1 (terms accepted, an invite code, ...)
 */
public record NewAccount(String username, String email, String passwordHash, Map<String, String> details) {

    public NewAccount {
        details = details == null ? Map.of() : Map.copyOf(details);
    }

    @Override
    public String toString() {
        return "NewAccount[username=" + username + ", details=" + details.keySet() + "]";
    }
}
