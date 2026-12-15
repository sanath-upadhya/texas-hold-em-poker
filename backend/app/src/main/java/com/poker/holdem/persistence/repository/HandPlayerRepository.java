package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.HandPlayerEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HandPlayerRepository extends JpaRepository<HandPlayerEntity, Long> {

    /** A user's hand history, most recent first. */
    Page<HandPlayerEntity> findByUserIdOrderByHandStartedAtDesc(UUID userId, Pageable pageable);

    /**
     * A user's seats in hands older than {@code beforeHandId}, newest first, with each hand and
     * its table loaded.
     */
    @Query("""
            SELECT p FROM HandPlayerEntity p JOIN FETCH p.hand h JOIN FETCH h.table
            WHERE p.user.id = :userId AND h.id < :beforeHandId ORDER BY h.id DESC
            """)
    List<HandPlayerEntity> findHistory(@Param("userId") UUID userId, @Param("beforeHandId") long beforeHandId,
                                       Pageable pageable);

    boolean existsByHandIdAndUserId(Long handId, UUID userId);

    /** Hands played and chips won minus lost, as {@code [count, sum]}. */
    @Query("SELECT count(p), coalesce(sum(p.netResult), 0) FROM HandPlayerEntity p WHERE p.user.id = :userId")
    List<Object[]> totals(@Param("userId") UUID userId);

    @Query("SELECT max(p.hand.id) FROM HandPlayerEntity p WHERE p.user.id = :userId AND p.hand.id < :handId")
    Optional<Long> findOlderHandId(@Param("userId") UUID userId, @Param("handId") long handId);

    @Query("SELECT min(p.hand.id) FROM HandPlayerEntity p WHERE p.user.id = :userId AND p.hand.id > :handId")
    Optional<Long> findNewerHandId(@Param("userId") UUID userId, @Param("handId") long handId);
}
