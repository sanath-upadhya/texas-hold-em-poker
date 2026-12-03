package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.TableSeatEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TableSeatRepository extends JpaRepository<TableSeatEntity, Long> {

    List<TableSeatEntity> findByTableIdOrderBySeatIndex(Long tableId);

    Optional<TableSeatEntity> findByTableIdAndUserId(Long tableId, UUID userId);

    List<TableSeatEntity> findByUserId(UUID userId);
}
