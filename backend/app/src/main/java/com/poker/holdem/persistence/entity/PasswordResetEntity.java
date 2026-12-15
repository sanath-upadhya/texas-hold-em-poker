package com.poker.holdem.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

/**
 * A "forgot password" request waiting for its emailed code. {@code userId} is null when no account
 * has the address: no email is sent and no code can match, but the API behaves the same.
 */
@Entity
@Table(name = "password_resets")
public class PasswordResetEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String email;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "code_hash", nullable = false)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_sent_at", nullable = false)
    private Instant lastSentAt;

    @Column(name = "window_started_at", nullable = false)
    private Instant windowStartedAt;

    @Column(name = "sends_in_window", nullable = false)
    private int sendsInWindow;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PasswordResetEntity() {
    }

    public PasswordResetEntity(UUID id, String email, Instant now) {
        this.id = id;
        this.email = email;
        this.windowStartedAt = now;
        this.sendsInWindow = 0;
    }

    /** The account the address belongs to now (null if none). */
    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    /** Records a newly sent code: it replaces the old one, resets attempts and starts a fresh expiry. */
    public void newCode(String codeHash, Instant now, Instant expiresAt, Duration sendWindow) {
        if (!now.isBefore(windowStartedAt.plus(sendWindow))) {
            windowStartedAt = now;
            sendsInWindow = 0;
        }
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
        this.attempts = 0;
        this.lastSentAt = now;
        this.sendsInWindow++;
    }

    public int recordFailedAttempt() {
        return ++attempts;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getLastSentAt() {
        return lastSentAt;
    }

    public Instant getWindowStartedAt() {
        return windowStartedAt;
    }

    public int getSendsInWindow() {
        return sendsInWindow;
    }
}
