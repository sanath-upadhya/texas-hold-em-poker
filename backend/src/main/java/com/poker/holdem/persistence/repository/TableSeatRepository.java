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

    /** Seated players per table, as {@code [tableId, count]} rows. */
    @Query("select s.table.id, count(s) from TableSeatEntity s group by s.table.id")
    List<Object[]> countByTable();
}
