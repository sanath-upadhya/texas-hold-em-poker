package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.TableStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PokerTableRepository extends JpaRepository<PokerTableEntity, Long> {

    List<PokerTableEntity> findByStatusOrderByName(TableStatus status);
}
