package io.github.sanathupadhya.auth;

import io.github.sanathupadhya.webbasics.ConflictException;
import java.util.Optional;

/**
 * What sign-up and password reset need besides {@link AuthAccounts}: creating accounts and changing
 * passwords. The app provides one bean of this (the starter's default users table does when the app
 * has no accounts of its own). Without one, sign-up and password reset are off.
 */
public interface AccountRegistry {

    /**
     * Throws {@link ConflictException} (409, with the field {@code username} or {@code email}) if
     * either already belongs to an account, ignoring case.
     */
    void ensureAvailable(String username, String email);

    /**
     * Creates the account once its email address is verified, in the starter's transaction. Checks
     * again that the name and address are free (409 if someone took them meanwhile).
     */
    AuthAccount create(NewAccount account);

    /** The account with this id, deleted ones left out. */
    Optional<AuthAccount> findById(String accountId);

    /** Stores a new password hash (already encoded) after a verified reset. */
    void changePassword(String accountId, String passwordHash);
}
