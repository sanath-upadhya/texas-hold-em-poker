package com.poker.holdem.leaderboard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class LeaderboardApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired HandRepository hands;
    @Autowired JdbcTemplate jdbc;
    @Autowired LeaderboardService leaderboard;

    private String aliceToken;
    private UserEntity alice;
    private UserEntity bob;
    private UserEntity carol;
    private PokerTableEntity table;
    private int handNumber;

    @BeforeEach
    void setUp() throws Exception {
        leaderboard.clearCache();
        aliceToken = register("alice");
        alice = users.findByUsernameIgnoreCase("alice").orElseThrow();
        bob = user("bob");
        carol = user("carol");
        table = tables.saveAndFlush(new PokerTableEntity("Leader Lane", 10, 5, 10, 0, 200, 1000));
    }

    @Test
    void ranksPlayersByNetChipsWon() throws Exception {
        saveHand(recently(), bob, Map.of(alice, -40L, bob, 90L, carol, -50L));
        saveHand(recently(), alice, Map.of(alice, 60L, bob, -60L));

        board(aliceToken, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("WEEK"))
                .andExpect(jsonPath("$.startsAt").isNotEmpty())
                .andExpect(jsonPath("$.endsAt").isNotEmpty())
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].rank").value(1))
                .andExpect(jsonPath("$.entries[0].name").value("bob"))
                .andExpect(jsonPath("$.entries[0].netChips").value(30))
                .andExpect(jsonPath("$.entries[0].handsPlayed").value(2))
                .andExpect(jsonPath("$.entries[0].handsWon").value(1))
                .andExpect(jsonPath("$.entries[0].you").value(false))
                .andExpect(jsonPath("$.entries[1].name").value("alice"))
                .andExpect(jsonPath("$.entries[1].netChips").value(20))
                .andExpect(jsonPath("$.entries[1].you").value(true))
                .andExpect(jsonPath("$.entries[2].name").value("carol"))
                .andExpect(jsonPath("$.entries[2].netChips").value(-50))
                .andExpect(jsonPath("$.you.rank").value(2))
                .andExpect(jsonPath("$.you.netChips").value(20));
    }

    @Test
    void tiesGoToMoreHandsWon() throws Exception {
        saveHand(recently(), carol, Map.of(carol, 50L, alice, -50L));
        saveHand(recently(), carol, Map.of(carol, 50L, alice, -50L));
        saveHand(recently(), bob, Map.of(bob, 100L, alice, -100L));

        board(aliceToken, "")
                .andExpect(jsonPath("$.entries[0].name").value("carol"))
                .andExpect(jsonPath("$.entries[0].handsWon").value(2))
                .andExpect(jsonPath("$.entries[1].name").value("bob"))
                .andExpect(jsonPath("$.entries[1].netChips").value(100));
    }

    @Test
    void periodsOnlyCountTheirOwnHands() throws Exception {
        Instant monthStart = LeaderboardPeriod.MONTH.start(clock.instant());
        saveHand(monthStart.minus(Duration.ofDays(40)), carol, Map.of(carol, 500L, alice, -500L));
        saveHand(recently(), bob, Map.of(bob, 20L, alice, -20L));

        board(aliceToken, "?period=week")
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.you.netChips").value(-20));
        board(aliceToken, "?period=MONTH")
                .andExpect(jsonPath("$.period").value("MONTH"))
                .andExpect(jsonPath("$.entries.length()").value(2));
        board(aliceToken, "?period=all")
                .andExpect(jsonPath("$.period").value("ALL"))
                .andExpect(jsonPath("$.startsAt").isEmpty())
                .andExpect(jsonPath("$.endsAt").isEmpty())
                .andExpect(jsonPath("$.entries[0].name").value("carol"))
                .andExpect(jsonPath("$.you.netChips").value(-520))
                .andExpect(jsonPath("$.you.handsPlayed").value(2));
    }

    @Test
    void privateTableHandsDontCount() throws Exception {
        saveHand(recently(), bob, Map.of(bob, 20L, alice, -20L));
        jdbc.update("UPDATE poker_tables SET host_user_id = ? WHERE id = ?", bob.getId(), table.getId());

        board(aliceToken, "")
                .andExpect(jsonPath("$.entries.length()").value(0))
                .andExpect(jsonPath("$.you").isEmpty());
    }

    @Test
    void youAreNullUntilYouPlayAHand() throws Exception {
        saveHand(recently(), bob, Map.of(bob, 20L, carol, -20L));

        board(aliceToken, "")
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.you").isEmpty());
    }

    @Test
    void deletedAccountsKeepTheirPlaceAsDeletedPlayer() throws Exception {
        saveHand(recently(), carol, Map.of(carol, 70L, alice, -70L));
        jdbc.update("UPDATE users SET username = 'deleted-0123', deleted_at = now() WHERE id = ?", carol.getId());

        String body = board(aliceToken, "")
                .andExpect(jsonPath("$.entries[0].name").value("Deleted player"))
                .andExpect(jsonPath("$.entries[0].deleted").value(true))
                .andExpect(jsonPath("$.entries[0].avatar").isEmpty())
                .andExpect(jsonPath("$.entries[0].netChips").value(70))
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(body).doesNotContain("deleted-0123", "carol");
    }

    @Test
    void showsTheTopFiftyAndYourOwnLineBelowThem() throws Exception {
        List<UserEntity> others = new ArrayList<>();
        for (int i = 0; i < 54; i++) {
            others.add(user("player" + i));
        }
        // Six hands of nine others plus alice: each other player wins chips, alice loses them all.
        for (int h = 0; h < 6; h++) {
            Map<UserEntity, Long> nets = new LinkedHashMap<>();
            long lost = 0;
            for (int i = 0; i < 9; i++) {
                long won = 100L + h * 9 + i;
                nets.put(others.get(h * 9 + i), won);
                lost += won;
            }
            nets.put(alice, -lost);
            saveHand(recently(), others.get(h * 9 + 8), nets);
        }

        board(aliceToken, "")
                .andExpect(jsonPath("$.entries.length()").value(50))
                .andExpect(jsonPath("$.entries[0].name").value("player53"))
                .andExpect(jsonPath("$.entries[49].rank").value(50))
                .andExpect(jsonPath("$.you.rank").value(55))
                .andExpect(jsonPath("$.you.you").value(true));
    }

    @Test
    void updatesAtMostOnceAMinute() throws Exception {
        saveHand(recently(), bob, Map.of(bob, 20L, alice, -20L));
        board(aliceToken, "").andExpect(jsonPath("$.entries.length()").value(2));

        saveHand(recently(), carol, Map.of(carol, 30L, alice, -30L));
        board(aliceToken, "").andExpect(jsonPath("$.entries.length()").value(2));

        clock.advance(Duration.ofSeconds(61));
        board(aliceToken, "").andExpect(jsonPath("$.entries.length()").value(3));
    }

    @Test
    void rejectsUnknownPeriods() throws Exception {
        board(aliceToken, "?period=year")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.period").value("Period must be week, month or all"));
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get("/api/leaderboard")).andExpect(status().isUnauthorized());
    }

    /** A moment that is in this week (and so this month) whatever day the tests run. */
    private Instant recently() {
        Instant now = clock.instant();
        Instant weekStart = LeaderboardPeriod.WEEK.start(now);
        Instant monthStart = LeaderboardPeriod.MONTH.start(now);
        Instant latestStart = weekStart.isAfter(monthStart) ? weekStart : monthStart;
        Instant candidate = now.minus(Duration.ofMinutes(1));
        return candidate.isBefore(latestStart) ? latestStart : candidate;
    }

    private UserEntity user(String name) {
        return users.saveAndFlush(new UserEntity(name, name + "@example.com", "hash", alice.getAvatar()));
    }

    /** A finished hand with the given net results; {@code winner} takes the pot. */
    private void saveHand(Instant endedAt, UserEntity winner, Map<UserEntity, Long> nets) {
        handNumber++;
        HandEntity hand = new HandEntity(table, handNumber, 0, endedAt.minus(Duration.ofMinutes(1)));
        hand.setEndedAt(endedAt);
        int seat = 0;
        long pot = 0;
        for (Map.Entry<UserEntity, Long> e : nets.entrySet()) {
            boolean won = e.getKey().equals(winner);
            hand.addPlayer(new HandPlayerEntity(e.getKey(), seat++, 1000, null,
                    won ? HandOutcome.WON_UNCONTESTED : HandOutcome.FOLDED, null, false, e.getValue()));
            pot += Math.max(0, -e.getValue());
        }
        PotEntity p = hand.addPot(new PotEntity(0, Math.max(pot, 1)));
        p.addWinner(new PotWinnerEntity(winner, Math.max(pot, 1)));
        hands.saveAndFlush(hand);
    }

    private ResultActions board(String token, String query) throws Exception {
        return mvc.perform(get("/api/leaderboard" + query).header("Authorization", "Bearer " + token));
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
