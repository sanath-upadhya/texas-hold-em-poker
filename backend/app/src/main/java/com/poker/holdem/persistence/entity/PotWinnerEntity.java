package com.poker.holdem.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A player's share of a pot. A split pot has several winners. */
@Entity
@Table(name = "pot_winners")
public class PotWinnerEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pot_id", nullable = false, updatable = false)
    private PotEntity pot;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Column(name = "amount_won", nullable = false, updatable = false)
    private long amountWon;

    protected PotWinnerEntity() {
    }

    public PotWinnerEntity(UserEntity user, long amountWon) {
        this.user = user;
        this.amountWon = amountWon;
    }

    void setPot(PotEntity pot) {
        this.pot = pot;
    }

    public Long getId() {
        return id;
    }

    public PotEntity getPot() {
        return pot;
    }

    public UserEntity getUser() {
        return user;
    }

    public long getAmountWon() {
        return amountWon;
    }
}
