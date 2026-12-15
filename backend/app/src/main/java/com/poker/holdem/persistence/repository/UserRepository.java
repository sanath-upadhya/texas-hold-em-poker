package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.Role;
import com.poker.holdem.persistence.entity.UserEntity;
import java.util.List;
import java.util.Optional;
import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByUsernameIgnoreCase(String username);

    Optional<UserEntity> findByEmailIgnoreCase(String email);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    /** Live accounts whose role isn't {@code role} (the staff, when {@code role} is PLAYER). */
    List<UserEntity> findByRoleNotAndDeletedAtIsNull(Role role);

    /** The role of a live, unlocked account; empty if it was deleted or locked or never existed. */
    @Query("select u.role from UserEntity u where u.id = :id and u.deletedAt is null and u.lockedAt is null")
    Optional<Role> findLiveRole(@Param("id") UUID id);

    /** Live, unlocked admins other than {@code id}. */
    @Query("select count(u) from UserEntity u where u.role = com.poker.holdem.persistence.entity.Role.ADMIN"
            + " and u.deletedAt is null and u.lockedAt is null and u.id <> :id")
    long countOtherActiveAdmins(@Param("id") UUID id);

    /** Loads the user and locks the row until the transaction ends (one balance change at a time). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserEntity u where u.id = :id")
    Optional<UserEntity> findAndLockById(@Param("id") UUID id);

    /**
     * Adds a guided tour to the ones the user has seen (once; 0 if it was already there). A plain
     * update that leaves {@code version} alone, so it never clashes with a balance change.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE users SET tours_seen = array_append(tours_seen, CAST(:tour AS text))"
            + " WHERE id = :id AND NOT (CAST(:tour AS text) = ANY(tours_seen))", nativeQuery = true)
    int markTourSeen(@Param("id") UUID id, @Param("tour") String tour);

    /**
     * Records that the user agreed to Terms {@code version} at {@code at}; leaves {@code version}
     * (the optimistic lock) alone so it can't clash with a chip balance change. 0 if already done.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE users SET terms_version = :version, terms_accepted_at = :at"
            + " WHERE id = :id AND terms_version IS DISTINCT FROM :version", nativeQuery = true)
    int acceptTerms(@Param("id") UUID id, @Param("version") String version, @Param("at") Instant at);
}
