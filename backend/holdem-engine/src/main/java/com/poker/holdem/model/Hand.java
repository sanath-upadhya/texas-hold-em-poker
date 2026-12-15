package com.poker.holdem.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** The state of a single deal, from hole cards to showdown. */
public class Hand {

    public static final int MAX_COMMUNITY_CARDS = 5;

    private final int handNumber;
    private final Deck deck;
    private final List<Card> communityCards = new ArrayList<>(MAX_COMMUNITY_CARDS);
    private final List<Pot> pots = new ArrayList<>();
    private final List<PlayerAction> actions = new ArrayList<>();
    private BettingRound round = BettingRound.PRE_FLOP;
    private long currentBet;

    public Hand(int handNumber, Deck deck, Collection<String> playerIds) {
        if (handNumber < 1) {
            throw new IllegalArgumentException("handNumber must be at least 1");
        }
        this.handNumber = handNumber;
        this.deck = Objects.requireNonNull(deck, "deck");
        this.pots.add(new Pot(playerIds));
    }

    public void addCommunityCard(Card card) {
        Objects.requireNonNull(card, "card");
        if (communityCards.size() >= MAX_COMMUNITY_CARDS) {
            throw new IllegalStateException("Board already has " + MAX_COMMUNITY_CARDS + " cards");
        }
        communityCards.add(card);
    }

    public void recordAction(PlayerAction action) {
        actions.add(Objects.requireNonNull(action, "action"));
    }

    public void addSidePot(Pot pot) {
        pots.add(Objects.requireNonNull(pot, "pot"));
    }

    /** Moves to the next betting round and resets the amount to call. */
    public void advanceRound() {
        round = round.next();
        currentBet = 0;
    }

    public void setCurrentBet(long currentBet) {
        if (currentBet < 0) {
            throw new IllegalArgumentException("currentBet must not be negative");
        }
        this.currentBet = currentBet;
    }

    public int getHandNumber() {
        return handNumber;
    }

    public Deck getDeck() {
        return deck;
    }

    public List<Card> getCommunityCards() {
        return Collections.unmodifiableList(communityCards);
    }

    public Pot getMainPot() {
        return pots.get(0);
    }

    public List<Pot> getPots() {
        return Collections.unmodifiableList(pots);
    }

    public long getTotalPot() {
        return pots.stream().mapToLong(Pot::getAmount).sum();
    }

    public List<PlayerAction> getActions() {
        return Collections.unmodifiableList(actions);
    }

    public BettingRound getRound() {
        return round;
    }

    /** The amount each player must have bet this round to stay in. */
    public long getCurrentBet() {
        return currentBet;
    }
}
