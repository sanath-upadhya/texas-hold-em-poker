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

/** A user currently sitting at a table, with the chips they have in play there. */
@Entity
@Table(name = "table_seats")
public class TableSeatEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "table_id", nullable = false, updatable = false)
    private PokerTableEntity table;

    @Column(name = "seat_index", nullable = false, updatable = false)
    private int seatIndex;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Column(nullable = false)
    private long stack;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SeatStatus status = SeatStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    protected TableSeatEntity() {
    }

    public TableSeatEntity(PokerTableEntity table, int seatIndex, UserEntity user, long stack) {
        this.table = table;
        this.seatIndex = seatIndex;
        this.user = user;
        this.stack = stack;
    }

    public Long getId() {
        return id;
    }

    public PokerTableEntity getTable() {
        return table;
    }

    public int getSeatIndex() {
        return seatIndex;
    }

    public UserEntity getUser() {
        return user;
    }

    public long getStack() {
        return stack;
    }

    public void setStack(long stack) {
        if (stack < 0) {
            throw new IllegalArgumentException("stack must not be negative");
        }
        this.stack = stack;
    }

    public SeatStatus getStatus() {
        return status;
    }

    public void setStatus(SeatStatus status) {
        this.status = status;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}
