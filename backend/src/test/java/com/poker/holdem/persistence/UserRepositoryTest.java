package com.poker.holdem.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;

class UserRepositoryTest extends PostgresTestBase {

    @Autowired UserRepository users;
    @Autowired ChipTransactionRepository transactions;
    @Autowired EntityManager em;

    @Test
    void savesUserAndFindsByUsernameIgnoringCase() {
        UserEntity saved = users.saveAndFlush(new UserEntity("Alice", "alice@example.com", "hash", Avatar.SPADE));

        assertNotNull(saved.getId());
        assertNotNull(saved.getCreatedAt());
        assertTrue(users.findByUsernameIgnoreCase("ALICE").isPresent());
        assertTrue(users.existsByEmailIgnoreCase("Alice@Example.com"));
    }

    @Test
    void usernameIsUniqueIgnoringCase() {
        users.saveAndFlush(new UserEntity("Bob", "bob@example.com", "hash", Avatar.SPADE));
        assertThrows(DataIntegrityViolationException.class,
                () -> users.saveAndFlush(new UserEntity("bob", "other@example.com", "hash", Avatar.SPADE)));
    }

    @Test
    void emailIsUniqueIgnoringCase() {
        users.saveAndFlush(new UserEntity("Carol", "carol@example.com", "hash", Avatar.SPADE));
        assertThrows(DataIntegrityViolationException.class,
                () -> users.saveAndFlush(new UserEntity("Carol2", "CAROL@example.com", "hash", Avatar.SPADE)));
    }

    @Test
    void staleBalanceUpdateIsRejected() {
        UserEntity user = users.saveAndFlush(new UserEntity("Dave", "dave@example.com", "hash", Avatar.SPADE));
        em.clear();

        UserEntity stale = users.findById(user.getId()).orElseThrow();
        em.detach(stale);

        // Another transaction changes the balance first.
        UserEntity fresh = users.findById(user.getId()).orElseThrow();
        fresh.credit(100);
        users.saveAndFlush(fresh);

        stale.credit(50);
        assertThrows(OptimisticLockingFailureException.class, () -> users.saveAndFlush(stale));
    }

    @Test
    void recordsChipTransactions() {
        UserEntity user = users.saveAndFlush(new UserEntity("Erin", "erin@example.com", "hash", Avatar.SPADE));
        user.credit(1000);
        transactions.save(new ChipTransactionEntity(user, ChipTransactionType.DEPOSIT, 1000, 1000, null));
        user.debit(200);
        transactions.save(new ChipTransactionEntity(user, ChipTransactionType.BUY_IN, -200, 800, null));
        em.flush();
        em.clear();

        var page = transactions.findByUserIdOrderByCreatedAtDesc(user.getId(), PageRequest.of(0, 10));
        assertEquals(2, page.getTotalElements());
        assertEquals(800, users.findById(user.getId()).orElseThrow().getChipBalance());
    }
}
