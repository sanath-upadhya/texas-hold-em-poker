package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.HandEntity;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HandRepository extends JpaRepository<HandEntity, Long> {

    Page<HandEntity> findByTableIdOrderByHandNumberDesc(Long tableId, Pageable pageable);

    /** The latest hand at a table, used to pick the next hand number. */
    Optional<HandEntity> findTopByTableIdOrderByHandNumberDesc(Long tableId);

    /** Marks a player's hole cards as seen by the table; answers the rows changed (0 or 1). */
    @Modifying
    @Query("""
            UPDATE HandPlayerEntity p SET p.cardsShown = true
            WHERE p.seatIndex = :seat
              AND p.hand.id = (SELECT h.id FROM HandEntity h WHERE h.table.id = :tableId AND h.handNumber = :handNumber)
            """)
    int markCardsShown(@Param("tableId") long tableId, @Param("handNumber") int handNumber, @Param("seat") int seat);
}
