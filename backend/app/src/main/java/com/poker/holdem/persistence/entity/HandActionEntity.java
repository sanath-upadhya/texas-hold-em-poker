package com.poker.holdem.persistence.entity;

import com.poker.holdem.model.BettingRound;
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
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

/**
 * A single action within a hand, including blinds, antes and returned bets. {@code sequence} gives
 * the order, starting at 1. {@code amount} is the chips this action moved; {@code streetTotal} is the
 * player's bet this street afterwards (null for antes, returns and hands saved before it existed).
 */
@Entity
@Table(name = "hand_actions")
public class HandActionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hand_id", nullable = false, updatable = false)
    private HandEntity hand;

    @Column(nullable = false, updatable = false)
    private int sequence;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Enumerated(EnumType.STRING)
    @Column(name = "betting_round", nullable = false, updatable = false, length = 16)
    private BettingRound bettingRound;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, updatable = false, length = 16)
    private HandActionType actionType;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(name = "street_total", updatable = false)
    private Long streetTotal;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected HandActionEntity() {
    }

    public HandActionEntity(int sequence, UserEntity user, BettingRound bettingRound,
                            HandActionType actionType, long amount, Long streetTotal) {
        this.sequence = sequence;
        this.user = user;
        this.bettingRound = bettingRound;
        this.actionType = actionType;
        this.amount = amount;
        this.streetTotal = streetTotal;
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

    public int getSequence() {
        return sequence;
    }

    public UserEntity getUser() {
        return user;
    }

    public BettingRound getBettingRound() {
        return bettingRound;
    }

    public HandActionType getActionType() {
        return actionType;
    }

    public long getAmount() {
        return amount;
    }

    public Long getStreetTotal() {
        return streetTotal;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
