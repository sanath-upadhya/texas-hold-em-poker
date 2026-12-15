package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.PendingRegistrationEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PendingRegistrationRepository extends JpaRepository<PendingRegistrationEntity, UUID> {

    /**
     * Loads and row-locks (SELECT ... FOR UPDATE) a pending registration, so two simultaneous
     * verify or resend requests for it are handled one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PendingRegistrationEntity p where p.id = :id")
    Optional<PendingRegistrationEntity> findByIdForUpdate(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PendingRegistrationEntity p where lower(p.email) = lower(:email)")
    Optional<PendingRegistrationEntity> findByEmailForUpdate(String email);

    @Modifying
    @Query("delete from PendingRegistrationEntity p where p.expiresAt < :cutoff")
    int deleteExpiredBefore(Instant cutoff);
}
