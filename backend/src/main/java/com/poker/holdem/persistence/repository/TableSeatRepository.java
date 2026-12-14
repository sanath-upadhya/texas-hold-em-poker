package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.TableSeatEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TableSeatRepository extends JpaRepository<TableSeatEntity, Long> {

    List<TableSeatEntity> findByTableIdOrderBySeatIndex(Long tableId);

    Optional<TableSeatEntity> findByTableIdAndUserId(Long tableId, UUID userId);

    List<TableSeatEntity> findByUserId(UUID userId);

    /** Chips the user has in front of them at tables (as of the last finished hand). */
    @Query("select coalesce(sum(s.stack), 0) from TableSeatEntity s where s.user.id = :userId")
    long sumStackByUserId(@Param("userId") UUID userId);

    /** Seats at these tables held by locked or deleted accounts, as {@code [tableId, userId]} rows. */
    @Query("select s.table.id, s.user.id from TableSeatEntity s where s.table.id in :tableIds"
            + " and (s.user.lockedAt is not null or s.user.deletedAt is not null)")
    List<Object[]> findBarredAt(@Param("tableIds") java.util.Collection<Long> tableIds);

    /**
     * Seats at these tables whose player hasn't been seen since {@code seenBefore} (no app page
     * open: an open table page renews {@code users.last_seen_at} every minute), as
     * {@code [tableId, userId]} rows. Accounts never seen are left alone.
     */
    @Query(value = "SELECT s.table_id, s.user_id FROM table_seats s JOIN users u ON u.id = s.user_id"
            + " WHERE s.table_id IN (:tableIds) AND u.last_seen_at < :seenBefore", nativeQuery = true)
    List<Object[]> findAwayAt(@Param("tableIds") java.util.Collection<Long> tableIds,
            @Param("seenBefore") java.time.Instant seenBefore);

    /** Seated players per table, as {@code [tableId, count]} rows. */
    @Query("select s.table.id, count(s) from TableSeatEntity s group by s.table.id")
    List<Object[]> countByTable();
}
