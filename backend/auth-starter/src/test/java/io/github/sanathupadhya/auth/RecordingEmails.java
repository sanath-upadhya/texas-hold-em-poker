package io.github.sanathupadhya.auth;

import io.github.sanathupadhya.auth.mail.VerificationEmailSender;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Keeps the codes instead of emailing them. */
final class RecordingEmails implements VerificationEmailSender {

    record Sent(String kind, String to, String username, String code) {
    }

    final List<Sent> sent = new ArrayList<>();

    @Override
    public void sendCode(String to, String username, String code, Duration validFor) {
        sent.add(new Sent("sign-up", to, username, code));
    }

    @Override
    public void sendPasswordResetCode(String to, String username, String code, Duration validFor) {
        sent.add(new Sent("reset", to, username, code));
    }

    String lastCode() {
        return sent.getLast().code();
    }
}
