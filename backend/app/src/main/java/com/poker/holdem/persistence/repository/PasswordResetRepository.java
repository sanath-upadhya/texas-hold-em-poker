package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.PasswordResetEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PasswordResetRepository extends JpaRepository<PasswordResetEntity, UUID> {

    /** Loads and row-locks a reset, so simultaneous confirm or resend requests run one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PasswordResetEntity r where r.id = :id")
    Optional<PasswordResetEntity> findByIdForUpdate(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PasswordResetEntity r where lower(r.email) = lower(:email)")
    Optional<PasswordResetEntity> findByEmailForUpdate(String email);

    @Modifying
    @Query("delete from PasswordResetEntity r where r.userId = :userId")
    int deleteByUserId(UUID userId);

    @Modifying
    @Query("delete from PasswordResetEntity r where r.expiresAt < :cutoff")
    int deleteExpiredBefore(Instant cutoff);
}
