package com.poker.holdem.persistence.entity;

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

/** An append-only record of one change to a user's chip balance. */
@Entity
@Table(name = "chip_transactions")
public class ChipTransactionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private ChipTransactionType type;

    /** Positive for chips added, negative for chips removed. */
    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(name = "balance_after", nullable = false, updatable = false)
    private long balanceAfter;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "table_id", updatable = false)
    private PokerTableEntity table;

    /** Why, for admin adjustments: the reason the admin gave. */
    @Column(updatable = false, length = 200)
    private String note;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ChipTransactionEntity() {
    }

    public ChipTransactionEntity(UserEntity user, ChipTransactionType type, long amount,
                                 long balanceAfter, PokerTableEntity table) {
        this.user = user;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.table = table;
    }

    /** An admin's adjustment, with their reason. */
    public static ChipTransactionEntity adjustment(UserEntity user, long amount, String reason) {
        ChipTransactionEntity t = new ChipTransactionEntity(user, ChipTransactionType.ADJUSTMENT, amount,
                user.getChipBalance(), null);
        t.note = reason;
        return t;
    }

    /** The invite bonus, naming the player who joined. */
    public static ChipTransactionEntity inviteBonus(UserEntity user, long amount, String newPlayer) {
        ChipTransactionEntity t = new ChipTransactionEntity(user, ChipTransactionType.INVITE_BONUS, amount,
                user.getChipBalance(), null);
        t.note = "Invited " + newPlayer;
        return t;
    }

    public Long getId() {
        return id;
    }

    public UserEntity getUser() {
        return user;
    }

    public ChipTransactionType getType() {
        return type;
    }

    public long getAmount() {
        return amount;
    }

    public long getBalanceAfter() {
        return balanceAfter;
    }

    public PokerTableEntity getTable() {
        return table;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
