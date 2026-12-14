package com.poker.holdem.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * A player account. {@code passwordHash} must hold a one-way hash (e.g. BCrypt), never the raw
 * password.
 *
 * <p>The {@code version} column enables optimistic locking: if two transactions load the same
 * user and both change the chip balance, the second commit fails instead of silently overwriting
 * the first.
 */
@Entity
@DynamicUpdate
@Table(name = "users")
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 32)
    private String username;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "chip_balance", nullable = false)
    private long chipBalance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Avatar avatar;

    /**
     * What the account may do beyond playing (new accounts get the column default, PLAYER). Set by
     * an admin (AdminRoleService) or scripts/set-role.sh. With {@code @DynamicUpdate}, saving a
     * user loaded before a role change writes only the columns it changed, so it can't undo it.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, insertable = false)
    private Role role = Role.PLAYER;

    @Version
    private long version;

    /** Set when the account was deleted (and anonymised); null for a live account. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** When an admin locked the account; null if it isn't locked. */
    @Column(name = "locked_at")
    private Instant lockedAt;

    /** When the user last claimed a free chip top-up; null if never. */
    @Column(name = "last_top_up_at")
    private Instant lastTopUpAt;

    /** Since when the user appears offline to friends; null if they don't. */
    @Column(name = "appear_offline_since")
    private Instant appearOfflineSince;

    /** False when the user turned table chat off (the app hides it). */
    @Column(name = "show_table_chat", nullable = false)
    private boolean showTableChat = true;

    /** False when the user turned the practice coach off (hints at practice tables). */
    @Column(name = "coach_hints", nullable = false)
    private boolean coachHints = true;

    /**
     * The guided tours ({@code user/Tour} ids) the user has finished or closed. Read only here:
     * {@link com.poker.holdem.persistence.repository.UserRepository#markTourSeen} adds to it
     * without touching {@code version}, so it can't clash with a chip balance change.
     */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "tours_seen", nullable = false, insertable = false, updatable = false,
            columnDefinition = "text[]")
    private String[] toursSeen = new String[0];

    /**
     * The Terms version ({@code legal/LegalTerms}) the user agreed to and when; NULL for accounts
     * from before the terms. Set at sign-up; later changed only by
     * {@link com.poker.holdem.persistence.repository.UserRepository#acceptTerms}.
     */
    @Column(name = "terms_version", length = 32, updatable = false)
    private String termsVersion;

    @Column(name = "terms_accepted_at", updatable = false)
    private Instant termsAcceptedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserEntity() {
    }

    public UserEntity(String username, String email, String passwordHash, Avatar avatar) {
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.avatar = avatar;
    }

    /** Records the Terms version agreed to at sign-up (before the row is first saved). */
    public void acceptedTerms(String version, Instant at) {
        this.termsVersion = version;
        this.termsAcceptedAt = at;
    }

    public String getTermsVersion() {
        return termsVersion;
    }

    public Instant getTermsAcceptedAt() {
        return termsAcceptedAt;
    }

    /** Adds chips to the balance. */
    public void credit(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        chipBalance += amount;
    }

    /** Removes chips from the balance, refusing to go below zero. */
    public void debit(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (amount > chipBalance) {
            throw new IllegalStateException("Insufficient chips: balance " + chipBalance + ", needed " + amount);
        }
        chipBalance -= amount;
    }

    /**
     * Deletes the account but keeps the row (hands and chip history refer to it): replaces the
     * username, email and password hash, drops the chips and records when.
     */
    public void anonymise(String placeholderUsername, String placeholderEmail, String unusableHash,
                          Instant now) {
        this.username = placeholderUsername;
        this.email = placeholderEmail;
        this.passwordHash = unusableHash;
        this.chipBalance = 0;
        this.deletedAt = now;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public Instant getLastTopUpAt() {
        return lastTopUpAt;
    }

    /** Adds a free top-up to the balance and records when (for the cooldown). */
    public void topUp(long amount, Instant now) {
        credit(amount);
        this.lastTopUpAt = now;
    }

    public Instant getAppearOfflineSince() {
        return appearOfflineSince;
    }

    /** Appear offline to friends from {@code now} (kept if already on), or show the real status again. */
    public void setAppearOffline(boolean appearOffline, Instant now) {
        if (!appearOffline) {
            this.appearOfflineSince = null;
        } else if (this.appearOfflineSince == null) {
            this.appearOfflineSince = now;
        }
    }

    public boolean isShowTableChat() {
        return showTableChat;
    }

    public java.util.List<String> getToursSeen() {
        return toursSeen == null ? java.util.List.of() : java.util.List.of(toursSeen);
    }

    public void setShowTableChat(boolean showTableChat) {
        this.showTableChat = showTableChat;
    }

    public boolean isCoachHints() {
        return coachHints;
    }

    public void setCoachHints(boolean coachHints) {
        this.coachHints = coachHints;
    }

    public Instant getLockedAt() {
        return lockedAt;
    }

    /** Locks the account (an admin did); null unlocks it. */
    public void setLockedAt(Instant lockedAt) {
        this.lockedAt = lockedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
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

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public long getChipBalance() {
        return chipBalance;
    }

    public Avatar getAvatar() {
        return avatar;
    }

    public void setAvatar(Avatar avatar) {
        this.avatar = avatar;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
