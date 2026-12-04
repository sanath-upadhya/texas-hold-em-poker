package com.poker.holdem.persistence.entity;

import com.poker.holdem.model.GameConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

/** A poker table's configuration. */
@Entity
@Table(name = "poker_tables")
public class PokerTableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(name = "max_seats", nullable = false)
    private int maxSeats;

    @Column(name = "small_blind", nullable = false)
    private long smallBlind;

    @Column(name = "big_blind", nullable = false)
    private long bigBlind;

    @Column(nullable = false)
    private long ante;

    @Column(name = "min_buy_in", nullable = false)
    private long minBuyIn;

    @Column(name = "max_buy_in", nullable = false)
    private long maxBuyIn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TableStatus status = TableStatus.OPEN;

    /** The public stake level this table belongs to (server-managed), or null. */
    @Column(name = "stake_level", length = 32)
    private String stakeLevel;

    /** The table's clock speed ({@code app.public-tables.speeds}), "normal" unless set. */
    @Column(nullable = false, length = 16)
    private String speed = "normal";

    /** Time per decision at this table, or null for the server default. */
    @Column(name = "action_timeout_ms")
    private Long actionTimeoutMs;

    /** Each player's time bank at this table, or null for the server default. */
    @Column(name = "time_bank_ms")
    private Long timeBankMs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PokerTableEntity() {
    }

    public PokerTableEntity(String name, int maxSeats, long smallBlind, long bigBlind, long ante,
                            long minBuyIn, long maxBuyIn) {
        this.name = name;
        this.maxSeats = maxSeats;
        this.smallBlind = smallBlind;
        this.bigBlind = bigBlind;
        this.ante = ante;
        this.minBuyIn = minBuyIn;
        this.maxBuyIn = maxBuyIn;
    }

    /** Builds the in-memory game settings, using the minimum buy-in as the starting stack. */
    public GameConfig toGameConfig() {
        return new GameConfig(smallBlind, bigBlind, ante, minBuyIn, maxSeats);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getMaxSeats() {
        return maxSeats;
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

    public long getMinBuyIn() {
        return minBuyIn;
    }

    public long getMaxBuyIn() {
        return maxBuyIn;
    }

    public TableStatus getStatus() {
        return status;
    }

    public void setStatus(TableStatus status) {
        this.status = status;
    }

    public String getStakeLevel() {
        return stakeLevel;
    }

    public String getSpeed() {
        return speed;
    }

    public Long getActionTimeoutMs() {
        return actionTimeoutMs;
    }

    public Long getTimeBankMs() {
        return timeBankMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
