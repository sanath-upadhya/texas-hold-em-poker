package com.poker.holdem.persistence.entity;

import com.poker.holdem.model.ActionType;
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

/** A single action within a hand. {@code sequence} gives the order, starting at 1. */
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
    private ActionType actionType;

    @Column(nullable = false, updatable = false)
    private long amount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected HandActionEntity() {
    }

    public HandActionEntity(int sequence, UserEntity user, BettingRound bettingRound,
                            ActionType actionType, long amount) {
        this.sequence = sequence;
        this.user = user;
        this.bettingRound = bettingRound;
        this.actionType = actionType;
        this.amount = amount;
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

    public ActionType getActionType() {
        return actionType;
    }

    public long getAmount() {
        return amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
