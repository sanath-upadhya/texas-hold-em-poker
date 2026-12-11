package com.poker.holdem.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.HandRank;
import com.poker.holdem.persistence.entity.HandActionEntity;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.HandOutcome;
import com.poker.holdem.persistence.entity.HandPlayerEntity;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.PotEntity;
import com.poker.holdem.persistence.entity.PotWinnerEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class HandHistoryApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired HandRepository hands;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    private String aliceToken;
    private UserEntity alice;
    private UserEntity bob;
    private UserEntity carol;
    private PokerTableEntity table;
    private int handNumber;

    @BeforeEach
    void setUp() throws Exception {
        aliceToken = register("alice");
        alice = users.findByUsernameIgnoreCase("alice").orElseThrow();
        bob = users.saveAndFlush(new UserEntity("bob", "bob@example.com", "hash", alice.getAvatar()));
        carol = users.saveAndFlush(new UserEntity("carol", "carol@example.com", "hash", alice.getAvatar()));
        table = tables.saveAndFlush(new PokerTableEntity("History Lane", 6, 5, 10, 0, 200, 1000));
    }

    @Test
    void listsYourHandsWithTotals() throws Exception {
        long id = saveShowdownHand();

        hands(aliceToken, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.hands.length()").value(1))
                .andExpect(jsonPath("$.hands[0].id").value(id))
                .andExpect(jsonPath("$.hands[0].tableName").value("History Lane"))
                .andExpect(jsonPath("$.hands[0].privateTable").value(false))
                .andExpect(jsonPath("$.hands[0].holeCards[0]").value("Ks"))
                .andExpect(jsonPath("$.hands[0].result").value("WON_SHOWDOWN"))
                .andExpect(jsonPath("$.hands[0].handName").value("Pair of Kings"))
                .andExpect(jsonPath("$.hands[0].foldedOn").isEmpty())
                .andExpect(jsonPath("$.hands[0].pot").value(195))
                .andExpect(jsonPath("$.hands[0].netResult").value(100));

        mvc.perform(get("/api/hands/stats").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handsPlayed").value(1))
                .andExpect(jsonPath("$.handsWon").value(1))
                .andExpect(jsonPath("$.netResult").value(100));
    }

    @Test
    void handDetailShowsTheActionButHidesCardsThatWereNotShown() throws Exception {
        long id = saveShowdownHand();

        String body = hand(aliceToken, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handNumber").value(handNumber))
                .andExpect(jsonPath("$.board.length()").value(5))
                .andExpect(jsonPath("$.pot").value(195))
                .andExpect(jsonPath("$.olderId").isEmpty())
                .andExpect(jsonPath("$.newerId").isEmpty())
                // alice: you, button, her own cards and hand
                .andExpect(jsonPath("$.players[0].you").value(true))
                .andExpect(jsonPath("$.players[0].position").value("BTN"))
                .andExpect(jsonPath("$.players[0].cards[1]").value("Qs"))
                .andExpect(jsonPath("$.players[0].handName").value("Pair of Kings"))
                // bob folded: cards hidden
                .andExpect(jsonPath("$.players[1].name").value("bob"))
                .andExpect(jsonPath("$.players[1].position").value("SB"))
                .andExpect(jsonPath("$.players[1].cards").isEmpty())
                .andExpect(jsonPath("$.players[1].handName").isEmpty())
                .andExpect(jsonPath("$.players[1].foldedOn").value("PRE_FLOP"))
                // carol mucked: cards and hand hidden
                .andExpect(jsonPath("$.players[2].outcome").value("MUCKED"))
                .andExpect(jsonPath("$.players[2].cards").isEmpty())
                .andExpect(jsonPath("$.players[2].handName").isEmpty())
                .andExpect(jsonPath("$.actions.length()").value(8))
                .andExpect(jsonPath("$.actions[0].type").value("SMALL_BLIND"))
                .andExpect(jsonPath("$.actions[2].type").value("RAISE"))
                .andExpect(jsonPath("$.actions[2].streetTotal").value(35))
                .andExpect(jsonPath("$.pots[0].winners[0].seat").value(0))
                .andExpect(jsonPath("$.pots[0].winners[0].amount").value(195))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("8c", "8d", "As", "2d", "ONE_PAIR");
    }

    @Test
    void cardsShownAfterTheHandAreVisible() throws Exception {
        long id = saveShowdownHand();
        jdbc.update("UPDATE hand_players SET cards_shown = TRUE WHERE hand_id = ? AND seat_index = 1", id);
        em.clear();

        hand(aliceToken, id)
                .andExpect(jsonPath("$.players[1].cards[0]").value("As"))
                .andExpect(jsonPath("$.players[1].handName").value("Pair of Twos"))
                .andExpect(jsonPath("$.players[2].cards").isEmpty());
    }

    @Test
    void deletedAccountsAreShownAsDeletedPlayer() throws Exception {
        long id = saveShowdownHand();
        jdbc.update("UPDATE users SET username = 'deleted-0123', deleted_at = now() WHERE id = ?", carol.getId());
        em.clear();

        String body = hand(aliceToken, id)
                .andExpect(jsonPath("$.players[2].name").value("Deleted player"))
                .andExpect(jsonPath("$.players[2].deleted").value(true))
                .andExpect(jsonPath("$.players[2].avatar").isEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("deleted-0123", "carol");
    }

    @Test
    void handsYouDidNotPlayAreNotFound() throws Exception {
        long id = saveShowdownHand();
        String dave = register("dave");

        hand(dave, id).andExpect(status().isNotFound());
        hand(aliceToken, id + 1000).andExpect(status().isNotFound());
        hands(dave, "").andExpect(jsonPath("$.hands.length()").value(0));
        mvc.perform(get("/api/hands/stats").header("Authorization", "Bearer " + dave))
                .andExpect(jsonPath("$.handsPlayed").value(0))
                .andExpect(jsonPath("$.handsWon").value(0))
                .andExpect(jsonPath("$.netResult").value(0));
    }

    @Test
    void pagesOlderHandsAndStepsBetweenThem() throws Exception {
        long first = saveShowdownHand();
        long second = saveShowdownHand();
        long third = saveShowdownHand();

        hands(aliceToken, "?size=2")
                .andExpect(jsonPath("$.hands[0].id").value(third))
                .andExpect(jsonPath("$.hands[1].id").value(second))
                .andExpect(jsonPath("$.hasMore").value(true));
        hands(aliceToken, "?size=2&before=" + second)
                .andExpect(jsonPath("$.hands.length()").value(1))
                .andExpect(jsonPath("$.hands[0].id").value(first))
                .andExpect(jsonPath("$.hasMore").value(false));
        hand(aliceToken, second)
                .andExpect(jsonPath("$.olderId").value(first))
                .andExpect(jsonPath("$.newerId").value(third));
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get("/api/hands")).andExpect(status().isUnauthorized());
    }

    /**
     * alice (button, KsQs) raises, bob (small blind) folds, carol (big blind, 8c8d) calls, bets and
     * calls on the flop, then mucks at showdown: alice wins 195 with a pair of kings.
     */
    private long saveShowdownHand() {
        handNumber++;
        HandEntity hand = new HandEntity(table, handNumber, 0, Instant.parse("2026-12-04T17:00:00Z"));
        hand.setBoard("Kh7d2c9s3h");
        hand.setEndedAt(Instant.parse("2026-12-04T17:01:00Z"));
        hand.addPlayer(new HandPlayerEntity(alice, 0, 1000, "KsQs", HandOutcome.SHOWDOWN, HandRank.ONE_PAIR, true, 100));
        hand.addPlayer(new HandPlayerEntity(bob, 1, 1000, "As2d", HandOutcome.FOLDED, null, false, -5));
        hand.addPlayer(new HandPlayerEntity(carol, 2, 1000, "8c8d", HandOutcome.MUCKED, HandRank.ONE_PAIR, false, -95));
        int seq = 1;
        hand.addAction(new HandActionEntity(seq++, bob, BettingRound.PRE_FLOP, HandActionType.SMALL_BLIND, 5, 5L));
        hand.addAction(new HandActionEntity(seq++, carol, BettingRound.PRE_FLOP, HandActionType.BIG_BLIND, 10, 10L));
        hand.addAction(new HandActionEntity(seq++, alice, BettingRound.PRE_FLOP, HandActionType.RAISE, 35, 35L));
        hand.addAction(new HandActionEntity(seq++, bob, BettingRound.PRE_FLOP, HandActionType.FOLD, 0, 5L));
        hand.addAction(new HandActionEntity(seq++, carol, BettingRound.PRE_FLOP, HandActionType.CALL, 25, 35L));
        hand.addAction(new HandActionEntity(seq++, carol, BettingRound.FLOP, HandActionType.CHECK, 0, 0L));
        hand.addAction(new HandActionEntity(seq++, alice, BettingRound.FLOP, HandActionType.BET, 60, 60L));
        hand.addAction(new HandActionEntity(seq, carol, BettingRound.FLOP, HandActionType.CALL, 60, 60L));
        PotEntity pot = hand.addPot(new PotEntity(0, 195));
        pot.addWinner(new PotWinnerEntity(alice, 195));
        long id = hands.saveAndFlush(hand).getId();
        em.clear();
        alice = users.findById(alice.getId()).orElseThrow();
        bob = users.findById(bob.getId()).orElseThrow();
        carol = users.findById(carol.getId()).orElseThrow();
        table = tables.findById(table.getId()).orElseThrow();
        return id;
    }

    private ResultActions hands(String token, String query) throws Exception {
        return mvc.perform(get("/api/hands" + query).header("Authorization", "Bearer " + token));
    }

    private ResultActions hand(String token, long id) throws Exception {
        return mvc.perform(get("/api/hands/" + id).header("Authorization", "Bearer " + token));
    }

    /** Full two-step registration; returns the access token. */
    private String register(String username) throws Exception {
        String email = username + "@example.com";
        String started = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username": "%s", "email": "%s", "password": "correct-horse", "acceptTerms": true}""".formatted(username, email)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String body = mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON).content("""
                {"registrationId": "%s", "code": "%s"}""".formatted(
                        JsonPath.read(started, "$.registrationId"), emails.lastCodeFor(email))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }
}
