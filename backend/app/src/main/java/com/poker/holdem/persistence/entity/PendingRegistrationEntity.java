package com.poker.holdem.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

/** A registration waiting for its email address to be verified with an emailed code. */
@Entity
@Table(name = "pending_registrations")
public class PendingRegistrationEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 32)
    private String username;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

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

    @Column(name = "terms_version", length = 32)
    private String termsVersion;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "invite_code", length = 16)
    private String inviteCode;

    @Column(name = "table_invite_code", length = 16)
    private String tableInviteCode;

    @Column(name = "signup_ip_hash", length = 64)
    private String signupIpHash;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PendingRegistrationEntity() {
    }

    public PendingRegistrationEntity(UUID id, String email, Instant now) {
        this.id = id;
        this.email = email;
        this.windowStartedAt = now;
        this.sendsInWindow = 0;
    }

    /** Sets (or replaces) the details and the code. Any previous code stops working. */
    public void update(String username, String passwordHash) {
        this.username = username;
        this.passwordHash = passwordHash;
    }

    /** Records a newly sent code: it replaces the old one, resets attempts and starts a fresh expiry. */
    public void newCode(String codeHash, Instant now, Instant expiresAt, java.time.Duration sendWindow) {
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

    /** The Terms version ticked on the sign-up form, and when. */
    public void acceptedTerms(String version, Instant at) {
        this.termsVersion = version;
        this.termsAcceptedAt = at;
    }

    /** Who invited them: a personal invite code and/or a private table's invite code (either may be null). */
    public void invitedWith(String inviteCode, String tableInviteCode) {
        this.inviteCode = inviteCode;
        this.tableInviteCode = tableInviteCode;
    }

    /** Keyed hash of the address the sign-up came from (only used for invite checks). */
    public void signedUpFrom(String ipHash) {
        this.signupIpHash = ipHash;
    }

    public String getSignupIpHash() {
        return signupIpHash;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public String getTableInviteCode() {
        return tableInviteCode;
    }

    public String getTermsVersion() {
        return termsVersion;
    }

    public Instant getTermsAcceptedAt() {
        return termsAcceptedAt;
    }

    public int recordFailedAttempt() {
        return ++attempts;
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public int getAttempts() {
        return attempts;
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
