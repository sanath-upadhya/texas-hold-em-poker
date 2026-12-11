package com.poker.holdem.legal;

/**
 * The Terms and Privacy policy players agree to. The text lives in the frontend
 * ({@code features/legal/}); when it changes in a way players must agree to again, set
 * {@link #VERSION} to the new "Last updated" date there: every account whose stored version
 * differs is asked to accept once more ({@code UserResponse.termsAccepted}).
 */
public final class LegalTerms {

    /** The current version, an ISO date matching the pages' "Last updated". */
    public static final String VERSION = "2026-12-11";

    private LegalTerms() {
    }

    public static boolean isCurrent(String acceptedVersion) {
        return VERSION.equals(acceptedVersion);
    }
}
