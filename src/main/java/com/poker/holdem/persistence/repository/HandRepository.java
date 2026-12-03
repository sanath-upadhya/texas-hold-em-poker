package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.HandEntity;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandRepository extends JpaRepository<HandEntity, Long> {

    Page<HandEntity> findByTableIdOrderByHandNumberDesc(Long tableId, Pageable pageable);

    /** The latest hand at a table, used to pick the next hand number. */
    Optional<HandEntity> findTopByTableIdOrderByHandNumberDesc(Long tableId);
}
