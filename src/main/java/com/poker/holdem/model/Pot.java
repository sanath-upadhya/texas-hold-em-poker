package com.poker.holdem.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A pot of chips and the players who can win it. A hand has one main pot plus a side pot for
 * each all-in that caps what some players can win.
 */
public class Pot {

    private long amount;
    private final Set<String> eligiblePlayerIds;

    public Pot(Collection<String> eligiblePlayerIds) {
        this.eligiblePlayerIds = new LinkedHashSet<>(eligiblePlayerIds);
    }

    public void add(long chips) {
        if (chips <= 0) {
            throw new IllegalArgumentException("chips must be positive");
        }
        amount += chips;
    }

    /** Removes a player's claim on this pot, e.g. when they fold. Their chips stay in. */
    public void removeEligible(String playerId) {
        eligiblePlayerIds.remove(playerId);
    }

    public boolean isEligible(String playerId) {
        return eligiblePlayerIds.contains(playerId);
    }

    public long getAmount() {
        return amount;
    }

    public Set<String> getEligiblePlayerIds() {
        return Collections.unmodifiableSet(eligiblePlayerIds);
    }
}
