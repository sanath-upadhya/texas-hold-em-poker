package com.poker.holdem.metrics;

import io.github.sanathupadhya.auth.LoginAttemptEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Counts auth-starter's login attempts as {@code holdem.logins} by result. */
@Component
class LoginMetrics {

    @EventListener
    void onLoginAttempt(LoginAttemptEvent event) {
        AppMetrics.login(event.outcome().tag());
    }
}
