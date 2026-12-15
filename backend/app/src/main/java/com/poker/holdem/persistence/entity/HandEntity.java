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
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A finished hand. Saving this entity also saves its players, actions and pots (cascade), so a
 * whole hand is written in one {@code save()} call within one transaction.
 */
@Entity
@Table(name = "hands")
public class HandEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "table_id", nullable = false, updatable = false)
    private PokerTableEntity table;

    @Column(name = "hand_number", nullable = false, updatable = false)
    private int handNumber;

    @Column(name = "dealer_seat", nullable = false, updatable = false)
    private int dealerSeat;

    /** Blinds and ante are copied from the table, since the table's settings may change later. */
    @Column(name = "small_blind", nullable = false, updatable = false)
    private long smallBlind;

    @Column(name = "big_blind", nullable = false, updatable = false)
    private long bigBlind;

    @Column(nullable = false, updatable = false)
    private long ante;

    /** Community cards as concatenated codes, e.g. {@code "AsKd7h2c9s"}. Empty if no flop. */
    @Column(nullable = false, length = 10)
    private String board = "";

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @OneToMany(mappedBy = "hand", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("seatIndex")
    private List<HandPlayerEntity> players = new ArrayList<>();

    @OneToMany(mappedBy = "hand", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence")
    private List<HandActionEntity> actions = new ArrayList<>();

    @OneToMany(mappedBy = "hand", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("potIndex")
    private List<PotEntity> pots = new ArrayList<>();

    protected HandEntity() {
    }

    public HandEntity(PokerTableEntity table, int handNumber, int dealerSeat, Instant startedAt) {
        this.table = table;
        this.handNumber = handNumber;
        this.dealerSeat = dealerSeat;
        this.smallBlind = table.getSmallBlind();
        this.bigBlind = table.getBigBlind();
        this.ante = table.getAnte();
        this.startedAt = startedAt;
    }

    public HandPlayerEntity addPlayer(HandPlayerEntity player) {
        player.setHand(this);
        players.add(player);
        return player;
    }

    public HandActionEntity addAction(HandActionEntity action) {
        action.setHand(this);
        actions.add(action);
        return action;
    }

    public PotEntity addPot(PotEntity pot) {
        pot.setHand(this);
        pots.add(pot);
        return pot;
    }

    public Long getId() {
        return id;
    }

    public PokerTableEntity getTable() {
        return table;
    }

    public int getHandNumber() {
        return handNumber;
    }

    public int getDealerSeat() {
        return dealerSeat;
    }

    public long getSmallBlind() {
        return smallBlind;
    }

    public long getBigBlind() {
        return bigBlind;
    }

    public long getAnte() {
        return ante;
    }

    public String getBoard() {
        return board;
    }

    public void setBoard(String board) {
        this.board = board;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Instant endedAt) {
        this.endedAt = endedAt;
    }

    public List<HandPlayerEntity> getPlayers() {
        return Collections.unmodifiableList(players);
    }

    public List<HandActionEntity> getActions() {
        return Collections.unmodifiableList(actions);
    }

    public List<PotEntity> getPots() {
        return Collections.unmodifiableList(pots);
    }
}
