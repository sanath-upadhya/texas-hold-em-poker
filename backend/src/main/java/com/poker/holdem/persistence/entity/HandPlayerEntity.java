package com.poker.holdem.persistence.entity;

import com.poker.holdem.model.HandRank;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One player's participation in a hand. */
@Entity
@Table(name = "hand_players")
public class HandPlayerEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hand_id", nullable = false, updatable = false)
    private HandEntity hand;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Column(name = "seat_index", nullable = false, updatable = false)
    private int seatIndex;

    @Column(name = "starting_stack", nullable = false, updatable = false)
    private long startingStack;

    /** Two card codes, e.g. {@code "AhKh"}. Null if not recorded. */
    @Column(name = "hole_cards", length = 4)
    private String holeCards;

    @Enumerated(EnumType.STRING)
    @Column(name = "final_status", nullable = false, length = 16)
    private HandOutcome finalStatus;

    /** Set only if the player reached showdown (showed or mucked). */
    @Enumerated(EnumType.STRING)
    @Column(name = "hand_rank", length = 16)
    private HandRank handRank;

    /** True if the other players saw the hole cards, at showdown or by showing after the hand. */
    @Column(name = "cards_shown", nullable = false)
    private boolean cardsShown;

    /** Chips won minus chips put in. */
    @Column(name = "net_result", nullable = false)
    private long netResult;

    protected HandPlayerEntity() {
    }

    public HandPlayerEntity(UserEntity user, int seatIndex, long startingStack, String holeCards,
                            HandOutcome finalStatus, HandRank handRank, boolean cardsShown, long netResult) {
        this.cardsShown = cardsShown;
        this.user = user;
        this.seatIndex = seatIndex;
        this.startingStack = startingStack;
        this.holeCards = holeCards;
        this.finalStatus = finalStatus;
        this.handRank = handRank;
        this.netResult = netResult;
    }

    void setHand(HandEntity hand) {
        this.hand = hand;
    }

    public Long getId() {
        return id;
    }

    public HandEntity getHand() {
        return hand;
    }

    public UserEntity getUser() {
        return user;
    }

    public int getSeatIndex() {
        return seatIndex;
    }

    public long getStartingStack() {
        return startingStack;
    }

    public String getHoleCards() {
        return holeCards;
    }

    public HandOutcome getFinalStatus() {
        return finalStatus;
    }

    public HandRank getHandRank() {
        return handRank;
    }

    public boolean isCardsShown() {
        return cardsShown;
    }

    public long getNetResult() {
        return netResult;
    }
}
