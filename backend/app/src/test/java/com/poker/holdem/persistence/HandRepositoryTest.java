package com.poker.holdem.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.HandActionEntity;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.HandOutcome;
import com.poker.holdem.persistence.entity.HandPlayerEntity;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.PotEntity;
import com.poker.holdem.persistence.entity.PotWinnerEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.HandPlayerRepository;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

class HandRepositoryTest extends PostgresTestBase {

    @Autowired HandRepository hands;
    @Autowired HandPlayerRepository handPlayers;
    @Autowired PokerTableRepository tables;
    @Autowired UserRepository users;
    @Autowired EntityManager em;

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
    void savesWholeHandInOneCall() {
        HandEntity hand = new HandEntity(table, 1, 0, Instant.now());
        hand.setBoard(Card.toCodes(Card.fromCodes("AsKd7h2c9s")));
        hand.addPlayer(new HandPlayerEntity(alice, 0, 500, "AhAd", HandOutcome.SHOWDOWN,
                HandRank.THREE_OF_A_KIND, true, 20));
        hand.addPlayer(new HandPlayerEntity(bob, 1, 500, "KcQc", HandOutcome.SHOWDOWN,
                HandRank.ONE_PAIR, true, -20));
        hand.addAction(new HandActionEntity(1, alice, BettingRound.PRE_FLOP, HandActionType.SMALL_BLIND, 5, 5L));
        hand.addAction(new HandActionEntity(2, bob, BettingRound.PRE_FLOP, HandActionType.BIG_BLIND, 10, 10L));
        hand.addAction(new HandActionEntity(3, alice, BettingRound.PRE_FLOP, HandActionType.CALL, 5, 10L));
        hand.addAction(new HandActionEntity(4, bob, BettingRound.PRE_FLOP, HandActionType.CHECK, 0, 10L));
        hand.addAction(new HandActionEntity(5, bob, BettingRound.FLOP, HandActionType.BET, 10, 10L));
        hand.addAction(new HandActionEntity(6, alice, BettingRound.FLOP, HandActionType.CALL, 10, 10L));
        PotEntity pot = hand.addPot(new PotEntity(0, 40));
        pot.addWinner(new PotWinnerEntity(alice, 40));
        hand.setEndedAt(Instant.now());

        Long id = hands.saveAndFlush(hand).getId();
        em.clear();

        HandEntity loaded = hands.findById(id).orElseThrow();
        assertEquals(5, Card.fromCodes(loaded.getBoard()).size());
        assertEquals(2, loaded.getPlayers().size());
        assertEquals(6, loaded.getActions().size());
        assertEquals(HandActionType.BIG_BLIND, loaded.getActions().get(1).getActionType());
        assertEquals(HandActionType.BET, loaded.getActions().get(4).getActionType());
        assertEquals(10L, loaded.getActions().get(4).getStreetTotal());
        assertEquals(40, loaded.getPots().get(0).getWinners().get(0).getAmountWon());
        assertEquals(10, loaded.getBigBlind());
    }

    @Test
    void findsUserHistoryAndLatestHand() {
        for (int n = 1; n <= 3; n++) {
            HandEntity hand = new HandEntity(table, n, 0, Instant.now().plusSeconds(n));
            hand.addPlayer(new HandPlayerEntity(alice, 0, 500, null, HandOutcome.FOLDED, null, false, -5));
            hands.save(hand);
        }
        em.flush();
        em.clear();

        assertEquals(3, hands.findTopByTableIdOrderByHandNumberDesc(table.getId())
                .orElseThrow().getHandNumber());
        var history = handPlayers.findByUserIdOrderByHandStartedAtDesc(alice.getId(), PageRequest.of(0, 2));
        assertEquals(3, history.getTotalElements());
        assertEquals(3, history.getContent().get(0).getHand().getHandNumber());
    }

    @Test
    void handNumberIsUniquePerTable() {
        hands.saveAndFlush(new HandEntity(table, 1, 0, Instant.now()));
        assertThrows(DataIntegrityViolationException.class,
                () -> hands.saveAndFlush(new HandEntity(table, 1, 0, Instant.now())));
    }

    @Test
    void boardMustBeEmptyOrThreeToFiveCards() {
        HandEntity hand = new HandEntity(table, 1, 0, Instant.now());
        hand.setBoard("AsKd");
        assertThrows(DataIntegrityViolationException.class, () -> hands.saveAndFlush(hand));
    }
}
