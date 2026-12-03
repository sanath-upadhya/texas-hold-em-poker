package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.HandPlayerEntity;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandPlayerRepository extends JpaRepository<HandPlayerEntity, Long> {

    /** A user's hand history, most recent first. */
    Page<HandPlayerEntity> findByUserIdOrderByHandStartedAtDesc(UUID userId, Pageable pageable);
}
