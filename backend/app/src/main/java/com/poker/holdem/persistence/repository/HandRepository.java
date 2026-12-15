package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.PotEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

    /** The pots of these hands, with their winners loaded. */
    @Query("""
            SELECT DISTINCT p FROM PotEntity p LEFT JOIN FETCH p.winners
            WHERE p.hand.id IN :handIds
            """)
    List<PotEntity> findPotsOfHands(@Param("handIds") Collection<Long> handIds);

    /** The street a user folded on in each of these hands, as {@code [handId, BettingRound]}. */
    @Query("""
            SELECT a.hand.id, a.bettingRound FROM HandActionEntity a
            WHERE a.hand.id IN :handIds AND a.user.id = :userId
              AND a.actionType = com.poker.holdem.persistence.entity.HandActionType.FOLD
            """)
    List<Object[]> findFoldStreets(@Param("userId") UUID userId, @Param("handIds") Collection<Long> handIds);

    /** How many hands the user won at least part of a pot in. */
    @Query("SELECT count(DISTINCT w.pot.hand.id) FROM PotWinnerEntity w WHERE w.user.id = :userId")
    long countHandsWon(@Param("userId") UUID userId);
}
