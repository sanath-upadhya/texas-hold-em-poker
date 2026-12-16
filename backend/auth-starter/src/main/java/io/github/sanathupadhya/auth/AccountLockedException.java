package io.github.sanathupadhya.auth;

/** The account is locked: right password, but no sign-in (403, title "Account locked"). */
public class AccountLockedException extends RuntimeException {

    public AccountLockedException(String message) {
        super(message);
    }
}
