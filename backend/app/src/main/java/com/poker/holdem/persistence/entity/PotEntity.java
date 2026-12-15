package com.poker.holdem.persistence.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The main pot ({@code potIndex} 0) or a side pot of a hand. */
@Entity
@Table(name = "pots")
public class PotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hand_id", nullable = false, updatable = false)
    private HandEntity hand;

    @Column(name = "pot_index", nullable = false, updatable = false)
    private int potIndex;

    @Column(nullable = false)
    private long amount;

    @OneToMany(mappedBy = "pot", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PotWinnerEntity> winners = new ArrayList<>();

    protected PotEntity() {
    }

    public PotEntity(int potIndex, long amount) {
        this.potIndex = potIndex;
        this.amount = amount;
    }

    public PotWinnerEntity addWinner(PotWinnerEntity winner) {
        winner.setPot(this);
        winners.add(winner);
        return winner;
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

    public int getPotIndex() {
        return potIndex;
    }

    public long getAmount() {
        return amount;
    }

    public List<PotWinnerEntity> getWinners() {
        return Collections.unmodifiableList(winners);
    }
}
