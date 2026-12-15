package com.poker.holdem.support;

import com.poker.holdem.auth.registration.EmailDeliveryException;
import com.poker.holdem.auth.registration.VerificationEmailSender;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records code emails instead of sending them; can be told to fail. */
public class RecordingEmailSender implements VerificationEmailSender {

    public enum Kind { SIGN_UP, PASSWORD_RESET }

    public record SentEmail(Kind kind, String to, String username, String code, Duration validFor) {
    }

    private final List<SentEmail> sent = new CopyOnWriteArrayList<>();
    private volatile boolean failing;

    @Override
    public void sendCode(String to, String username, String code, Duration validFor) {
        record(Kind.SIGN_UP, to, username, code, validFor);
    }

    @Override
    public void sendPasswordResetCode(String to, String username, String code, Duration validFor) {
        record(Kind.PASSWORD_RESET, to, username, code, validFor);
    }

    private void record(Kind kind, String to, String username, String code, Duration validFor) {
        if (failing) {
            throw new EmailDeliveryException(new RuntimeException("simulated SMTP failure"));
        }
        sent.add(new SentEmail(kind, to, username, code, validFor));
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
