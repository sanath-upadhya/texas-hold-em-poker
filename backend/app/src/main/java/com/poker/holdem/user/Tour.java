package com.poker.holdem.user;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The app's guided tours, one per page that has one. The app starts some by itself the first time
 * (the lobby one after sign-up); {@code users.tours_seen} remembers which ones a player has
 * finished or closed so that happens once per account, on every device.
 */
public enum Tour {
    LOBBY, TABLE, PRACTICE, PROFILE, HISTORY, LEADERBOARD;

    /** The id in the API and in {@code users.tours_seen}: the name in lower case. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Tour> fromId(String id) {
        return Arrays.stream(values()).filter(t -> t.id().equals(id)).findFirst();
    }
}
