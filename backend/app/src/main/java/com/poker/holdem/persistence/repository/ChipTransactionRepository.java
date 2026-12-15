package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChipTransactionRepository extends JpaRepository<ChipTransactionEntity, Long> {

    Page<ChipTransactionEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}
