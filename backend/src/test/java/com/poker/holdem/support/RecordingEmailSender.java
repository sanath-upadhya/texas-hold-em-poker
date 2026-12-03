package com.poker.holdem.support;

import com.poker.holdem.auth.registration.EmailDeliveryException;
import com.poker.holdem.auth.registration.VerificationEmailSender;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records verification emails instead of sending them; can be told to fail. */
public class RecordingEmailSender implements VerificationEmailSender {

    public record SentEmail(String to, String username, String code, Duration validFor) {
    }

    private final List<SentEmail> sent = new CopyOnWriteArrayList<>();
    private volatile boolean failing;

    @Override
    public void sendCode(String to, String username, String code, Duration validFor) {
        if (failing) {
            throw new EmailDeliveryException(new RuntimeException("simulated SMTP failure"));
        }
        sent.add(new SentEmail(to, username, code, validFor));
    }

    public List<SentEmail> sent() {
        return List.copyOf(sent);
    }

    /** The code in the most recent email to this address. */
    public String lastCodeFor(String email) {
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i).to().equalsIgnoreCase(email)) {
                return sent.get(i).code();
            }
        }
        throw new AssertionError("No verification email sent to " + email);
    }

    public void setFailing(boolean failing) {
        this.failing = failing;
    }

    public void reset() {
        sent.clear();
        failing = false;
    }
}
