package com.poker.holdem.persistence.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.random.RandomGenerator;

/**
 * The preset avatars a player can pick. Stored by name in {@code users.avatar}, so adding one
 * needs no migration (but never rename or remove one that users may have). The frontend draws
 * each one; it gets this list from the generated API types.
 */
@Schema(enumAsRef = true) // one named type in the API docs (Avatar), not repeated inline
public enum Avatar {
    // Poker
    SPADE, HEART, DIAMOND, CLUB, CHIP, ACE, DEALER, CROWN,
    // Animals
    FOX, OWL, CAT, BEAR, PANDA, SHARK, FROG, PENGUIN;

    private static final Avatar[] ALL = values();

    /** A random avatar, given to new accounts. */
    public static Avatar random(RandomGenerator random) {
        return ALL[random.nextInt(ALL.length)];
    }
}
