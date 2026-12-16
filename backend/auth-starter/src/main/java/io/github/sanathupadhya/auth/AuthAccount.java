package io.github.sanathupadhya.auth;

/**
 * An account as login sees it.
 *
 * @param id the account's id, which becomes the token's subject ({@code sub}) and so the
 *     principal's name on every signed-in request
 * @param username also put in the token, as the {@code username} claim
 * @param passwordHash the stored hash, in the app's {@code PasswordEncoder} format
 * @param locked a locked account can't sign in, even with the right password (403)
 */
public record AuthAccount(String id, String username, String passwordHash, boolean locked) {

    @Override
    public String toString() {
        return "AuthAccount[id=" + id + ", username=" + username + ", locked=" + locked + "]";
    }
}
