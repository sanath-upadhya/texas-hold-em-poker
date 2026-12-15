package io.github.sanathupadhya.webbasics;

/** Helpers that keep personal data out of the logs. Passwords and codes are never logged at all. */
public final class LogValues {

    private LogValues() {
    }

    /** {@code alice@example.com} becomes {@code a***@example.com} (ASCII, so any console shows it). */
    public static String maskEmail(String email) {
        if (email == null) {
            return "-";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    /**
     * What someone typed into the login box: a username is logged as is, an email address masked.
     * Cut to 64 characters and stripped of control characters so it can't forge log lines.
     */
    public static String loginName(String login) {
        if (login == null) {
            return "-";
        }
        String clean = login.replaceAll("\\p{Cntrl}", "?");
        if (clean.length() > 64) {
            clean = clean.substring(0, 64) + "…";
        }
        return clean.contains("@") ? maskEmail(clean) : clean;
    }
}
