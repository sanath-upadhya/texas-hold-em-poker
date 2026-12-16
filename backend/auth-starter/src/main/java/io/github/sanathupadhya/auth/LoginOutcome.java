package io.github.sanathupadhya.auth;

import java.util.Locale;

/** How a login attempt ended, in {@link LoginAttemptEvent}. */
public enum LoginOutcome {
    SUCCESS,
    UNKNOWN_USER,
    WRONG_PASSWORD,
    PASSWORD_TOO_LONG,
    LOCKED,
    /** Refused before the password was checked: too many failures ({@code auth.login-limit}). */
    RATE_LIMITED;

    /** Lower case with underscores, e.g. {@code wrong_password}: for metric tags. */
    public String tag() {
        return name().toLowerCase(Locale.ROOT);
    }
}
