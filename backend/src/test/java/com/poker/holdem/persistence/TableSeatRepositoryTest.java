package com.poker.holdem.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.TableSeatEntity;
import com.poker.holdem.persistence.entity.TableStatus;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.TableSeatRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class TableSeatRepositoryTest extends PostgresTestBase {

    @Autowired PokerTableRepository tables;
    @Autowired TableSeatRepository seats;
    @Autowired UserRepository users;

    private PokerTableEntity table;
    private UserEntity alice;
    private UserEntity bob;

    @BeforeEach
    void setUp() {
        table = tables.saveAndFlush(new PokerTableEntity("Main", 6, 5, 10, 0, 200, 1000));
        alice = users.saveAndFlush(new UserEntity("alice", "alice@example.com", "hash", Avatar.SPADE));
        bob = users.saveAndFlush(new UserEntity("bob", "bob@example.com", "hash", Avatar.SPADE));
    }

    @Test
    void seatsPlayersInOrder() {
        seats.save(new TableSeatEntity(table, 4, bob, 500));
        seats.saveAndFlush(new TableSeatEntity(table, 1, alice, 300));

        var seated = seats.findByTableIdOrderBySeatIndex(table.getId());
        assertEquals(2, seated.size());
        assertEquals(1, seated.get(0).getSeatIndex());
        // The starter tables from V5 are open too.
        assertTrue(tables.findByStatusOrderByName(TableStatus.OPEN).stream()
                .anyMatch(t -> t.getId().equals(table.getId())));
    }

    @Test
    void seatCannotBeTakenTwice() {
        seats.saveAndFlush(new TableSeatEntity(table, 1, alice, 300));
        assertThrows(DataIntegrityViolationException.class,
                () -> seats.saveAndFlush(new TableSeatEntity(table, 1, bob, 300)));
    }

    @Test
    void userCannotSitTwiceAtSameTable() {
        seats.saveAndFlush(new TableSeatEntity(table, 1, alice, 300));
        assertThrows(DataIntegrityViolationException.class,
                () -> seats.saveAndFlush(new TableSeatEntity(table, 2, alice, 300)));
    }

    @Test
    void tableRulesAreEnforcedByDatabase() {
        // big blind smaller than small blind
        assertThrows(DataIntegrityViolationException.class,
                () -> tables.saveAndFlush(new PokerTableEntity("Bad", 6, 10, 5, 0, 200, 1000)));
    }
}
