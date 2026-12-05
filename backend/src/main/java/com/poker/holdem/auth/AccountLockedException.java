package com.poker.holdem.auth;

/** The account was locked by an admin: right password, but no sign-in (403). */
public class AccountLockedException extends RuntimeException {

    public AccountLockedException() {
        super("This account is locked. If you think this is a mistake, contact us through the links below.");
    }
}
