package com.poker.holdem.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.HandOutcome;
import com.poker.holdem.persistence.entity.HandPlayerEntity;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AnalyticsApiTest extends ApiTestBase {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata"); // UTC+05:30

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired HandRepository hands;
    @Autowired JdbcTemplate jdbc;
    @Autowired AnalyticsService analytics;

    private String staffToken;
    private UserEntity bob;
    private UserEntity carol;
    private PokerTableEntity table;
    private int handNumber;
    /** "Today": 12:00 UTC (17:30 in Kolkata), years ahead so no other test's rows fall in range. */
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        analytics.clearCache();
        today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).plusDays(1000);
        clock.advance(Duration.between(clock.instant(), utc(today, 12, 0)));

        staffToken = register("alice");
        jdbc.update("UPDATE users SET role = 'ANALYTICS' WHERE username = 'alice'");
        bob = user("bob", utc(today.minusDays(1), 12, 0));
        carol = user("carol", today.atTime(0, 10).atZone(KOLKATA).toInstant()); // 18:40 UTC the day before
        user("dave", utc(today.minusDays(5), 12, 0));
        table = tables.saveAndFlush(new PokerTableEntity("Stats Street", 10, 5, 10, 0, 200, 1000));
        hand(utc(today, 1, 0), bob, carol);                 // 06:30 in Kolkata
        hand(utc(today.minusDays(1), 20, 0), bob);          // 01:30 the next day in Kolkata
    }

    @Test
    void countsEachDayInTheViewersTimeZone() throws Exception {
        summary("?days=7&tz=Asia/Kolkata")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7))
                .andExpect(jsonPath("$.timeZone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.from").value(today.minusDays(6).toString()))
                .andExpect(jsonPath("$.to").value(today.toString()))
                .andExpect(jsonPath("$.signUps").value(3))
                .andExpect(jsonPath("$.activePlayers").value(2))
                .andExpect(jsonPath("$.handsPlayed").value(2))
                .andExpect(jsonPath("$.daily.length()").value(7))
                .andExpect(jsonPath("$.daily[6].date").value(today.toString()))
                .andExpect(jsonPath("$.daily[6].signUps").value(1))
                .andExpect(jsonPath("$.daily[6].handsPlayed").value(2))
                .andExpect(jsonPath("$.daily[6].activePlayers").value(2))
                .andExpect(jsonPath("$.daily[5].signUps").value(1))
                .andExpect(jsonPath("$.daily[5].handsPlayed").value(0))
                .andExpect(jsonPath("$.daily[1].signUps").value(1))
                .andExpect(jsonPath("$.daily[0].signUps").value(0));
    }

    @Test
    void utcCutsTheSameRowsDifferently() throws Exception {
        summary("?days=7")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("UTC"))
                .andExpect(jsonPath("$.daily[6].signUps").value(0))
                .andExpect(jsonPath("$.daily[6].handsPlayed").value(1))
                .andExpect(jsonPath("$.daily[6].activePlayers").value(2))
                .andExpect(jsonPath("$.daily[5].signUps").value(2))
                .andExpect(jsonPath("$.daily[5].handsPlayed").value(1))
                .andExpect(jsonPath("$.daily[5].activePlayers").value(1));
    }

    @Test
    void defaultsToThirtyDays() throws Exception {
        summary("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(30))
                .andExpect(jsonPath("$.daily.length()").value(30))
                .andExpect(jsonPath("$.from").value(today.minusDays(29).toString()));
        summary("?days=90").andExpect(jsonPath("$.daily.length()").value(90));
    }

    @Test
    void registeredCountsEveryAccountSoFar() throws Exception {
        long all = jdbc.queryForObject("SELECT count(*) FROM users", Long.class);

        summary("?days=7").andExpect(jsonPath("$.registered").value(all));
    }

    @Test
    void countsDeletedAccountsByPlayersAndAdmins() throws Exception {
        long deletedBefore = jdbc.queryForObject("SELECT count(*) FROM users WHERE deleted_at IS NOT NULL", Long.class);
        jdbc.update("UPDATE users SET deleted_at = ? WHERE id = ?", Timestamp.from(utc(today, 9, 0)), bob.getId());
        jdbc.update("UPDATE users SET deleted_at = ? WHERE id = ?", Timestamp.from(utc(today.minusDays(2), 9, 0)),
                carol.getId());
        // An admin deleted carol; bob deleted his own account.
        jdbc.update("INSERT INTO admin_actions (admin_id, target_id, action, reason) VALUES (NULL, ?, 'DELETE', 'x')",
                carol.getId());

        summary("?days=7")
                .andExpect(jsonPath("$.deleted").value(deletedBefore + 2))
                .andExpect(jsonPath("$.deletions").value(2))
                .andExpect(jsonPath("$.deletionsByAdmin").value(1))
                .andExpect(jsonPath("$.daily[6].deletions").value(1))
                .andExpect(jsonPath("$.daily[4].deletions").value(1))
                .andExpect(jsonPath("$.daily[5].deletions").value(0));
    }

    @Test
    void playingNowCountsSeatedPlayersLive() throws Exception {
        String before = summary("?days=7").andReturn().getResponse().getContentAsString();
        long players = ((Number) JsonPath.read(before, "$.playingNow")).longValue();
        long tablesInPlay = ((Number) JsonPath.read(before, "$.tablesInPlay")).longValue();

        jdbc.update("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (?, 0, ?, 500)",
                table.getId(), bob.getId());
        jdbc.update("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (?, 1, ?, 500)",
                table.getId(), carol.getId());

        // Not cached, unlike the rest.
        summary("?days=7")
                .andExpect(jsonPath("$.playingNow").value(players + 2))
                .andExpect(jsonPath("$.tablesInPlay").value(tablesInPlay + 1));
    }

    @Test
    void numbersAreWorkedOutAtMostEveryFiveMinutes() throws Exception {
        summary("?days=7").andExpect(jsonPath("$.handsPlayed").value(2));
        String first = JsonPath.read(summary("?days=7").andReturn().getResponse().getContentAsString(), "$.updatedAt");

        hand(clock.instant().minus(Duration.ofMinutes(1)), carol);
        summary("?days=7")
                .andExpect(jsonPath("$.handsPlayed").value(2))
                .andExpect(jsonPath("$.updatedAt").value(first));

        clock.advance(AnalyticsService.CACHE_FOR.plusSeconds(1));
        summary("?days=7").andExpect(jsonPath("$.handsPlayed").value(3));
    }

    @Test
    void refusesOtherRanges() throws Exception {
        summary("?days=10")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.days").value("Days must be 7, 30 or 90"));
    }

    @Test
    void refusesUnknownTimeZonesAndBareOffsets() throws Exception {
        summary("?tz=Mars/Olympus")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.tz").value("Unknown time zone"));
        summary("?tz=%2B05:30")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.tz").isNotEmpty());
        summary("?tz=Z").andExpect(status().isOk()).andExpect(jsonPath("$.timeZone").value("UTC"));
    }

    @Test
    void playersCantSeeIt() throws Exception {
        String player = register("erin");

        mvc.perform(get("/api/analytics/summary").header("Authorization", "Bearer " + player))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminsCanSeeIt() throws Exception {
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE username = 'alice'");

        summary("?days=7").andExpect(status().isOk());
    }

    private static Instant utc(LocalDate day, int hour, int minute) {
        return day.atTime(LocalTime.of(hour, minute)).toInstant(ZoneOffset.UTC);
    }

    private UserEntity user(String name, Instant createdAt) {
        UserEntity user = users.saveAndFlush(new UserEntity(name, name + "@example.com", "hash",
                users.findByUsernameIgnoreCase("alice").orElseThrow().getAvatar()));
        jdbc.update("UPDATE users SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), user.getId());
        return user;
    }

    private void hand(Instant endedAt, UserEntity... players) {
        handNumber++;
        HandEntity hand = new HandEntity(table, handNumber, 0, endedAt.minus(Duration.ofMinutes(1)));
        hand.setEndedAt(endedAt);
        int seat = 0;
        for (UserEntity p : List.of(players)) {
            hand.addPlayer(new HandPlayerEntity(p, seat++, 1000, null, HandOutcome.FOLDED, null, false, 0));
        }
        hands.saveAndFlush(hand);
    }

    private ResultActions summary(String query) throws Exception {
        return mvc.perform(get("/api/analytics/summary" + query).header("Authorization", "Bearer " + staffToken));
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
