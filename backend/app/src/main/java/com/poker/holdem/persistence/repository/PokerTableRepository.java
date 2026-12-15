package com.poker.holdem.persistence.repository;

import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.TableStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PokerTableRepository extends JpaRepository<PokerTableEntity, Long> {

    List<PokerTableEntity> findByStatusOrderByName(TableStatus status);

    /** The table, share-locked until the transaction ends (so it can't be closed meanwhile). */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select t from PokerTableEntity t where t.id = :id")
    Optional<PokerTableEntity> findAndLockById(@Param("id") Long id);
}
