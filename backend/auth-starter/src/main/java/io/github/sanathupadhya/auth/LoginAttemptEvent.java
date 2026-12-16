package io.github.sanathupadhya.auth;

/**
 * Published (synchronously) after every login attempt, for metrics or anything else the app does on
 * sign-in. {@code accountId} is null when no account matched.
 */
public record LoginAttemptEvent(String accountId, LoginOutcome outcome, String ip) {
}
