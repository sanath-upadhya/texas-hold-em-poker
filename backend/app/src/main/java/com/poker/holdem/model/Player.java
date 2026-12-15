package com.poker.holdem.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A player at the table, with their chip stack and per-hand state. */
public class Player {

    public static final int HOLE_CARD_COUNT = 2;

    private final String id;
    private final String name;
    private long chips;
    private long currentBet;
    private final List<Card> holeCards = new ArrayList<>(HOLE_CARD_COUNT);
    private PlayerStatus status;

    public Player(String id, String name, long chips) {
        this.id = requireNonBlank(id, "id");
        this.name = requireNonBlank(name, "name");
        if (chips < 0) {
            throw new IllegalArgumentException("chips must not be negative");
        }
        this.chips = chips;
        this.status = chips > 0 ? PlayerStatus.ACTIVE : PlayerStatus.BUSTED;
    }

    public void receiveCard(Card card) {
        Objects.requireNonNull(card, "card");
        if (holeCards.size() >= HOLE_CARD_COUNT) {
            throw new IllegalStateException("Player already has " + HOLE_CARD_COUNT + " hole cards");
        }
        holeCards.add(card);
    }

    /**
     * Moves {@code amount} chips from the stack into this player's bet for the current round.
     * If this uses the whole stack the player goes all-in.
     */
    public void bet(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("bet amount must be positive");
        }
        if (amount > chips) {
            throw new IllegalArgumentException("bet of " + amount + " exceeds stack of " + chips);
        }
        if (status != PlayerStatus.ACTIVE) {
            throw new IllegalStateException("Player cannot bet while " + status);
        }
        chips -= amount;
        currentBet += amount;
        if (chips == 0) {
            status = PlayerStatus.ALL_IN;
        }
    }

    public void fold() {
        if (status != PlayerStatus.ACTIVE) {
            throw new IllegalStateException("Player cannot fold while " + status);
        }
        status = PlayerStatus.FOLDED;
    }

    /** Adds winnings or a rebuy to the stack. */
    public void addChips(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        chips += amount;
        if (status == PlayerStatus.BUSTED) {
            status = PlayerStatus.ACTIVE;
        }
    }

    /** Clears the bet at the end of a betting round (the chips have already moved to the pot). */
    public void resetCurrentBet() {
        currentBet = 0;
    }

    /** Clears hole cards and bets ready for the next deal. */
    public void resetForNewHand() {
        holeCards.clear();
        currentBet = 0;
        if (status == PlayerStatus.SITTING_OUT) {
            return;
        }
        status = chips > 0 ? PlayerStatus.ACTIVE : PlayerStatus.BUSTED;
    }

    public void sitOut() {
        status = PlayerStatus.SITTING_OUT;
    }

    public void sitIn() {
        if (status == PlayerStatus.SITTING_OUT) {
            status = chips > 0 ? PlayerStatus.ACTIVE : PlayerStatus.BUSTED;
        }
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public long getChips() {
        return chips;
    }

    public long getCurrentBet() {
        return currentBet;
    }

    public List<Card> getHoleCards() {
        return Collections.unmodifiableList(holeCards);
    }

    public PlayerStatus getStatus() {
        return status;
    }

    /** True if the player still has a claim on the pot this hand. */
    public boolean isInHand() {
        return status == PlayerStatus.ACTIVE || status == PlayerStatus.ALL_IN;
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    @Override
    public String toString() {
        return "Player[" + name + ", chips=" + chips + ", status=" + status + "]";
    }
}
