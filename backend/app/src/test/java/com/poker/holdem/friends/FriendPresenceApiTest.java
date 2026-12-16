package com.poker.holdem.friends;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.auth.TokenService;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Which friends are online, against a real Postgres: last seen, playing at tables, practising.
 * Uses the default settings (online for 2 minutes, last seen written at most once a minute).
 */
class FriendPresenceApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    private String alice;
    private String bob;
    private UUID bobId;

    @BeforeEach
    void setUp() throws Exception {
        alice = user("alice");
        bob = user("bob");
        bobId = id("bob");
        mvc.perform(post("/api/friends/requests").header("Authorization", "Bearer " + alice)
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"bob\"}")).andExpect(status().isOk());
        jdbc.sql("UPDATE friendships SET status = 'ACCEPTED', accepted_at = now() WHERE addressee_id = :b")
                .param("b", bobId).update();
    }

    @Test
    void neverSeenIsOffline() throws Exception {
        friend()
                .andExpect(jsonPath("$.friends[0].username").value("bob"))
                .andExpect(jsonPath("$.friends[0].online").value(false))
                .andExpect(jsonPath("$.friends[0].lastSeenAt").isEmpty())
                .andExpect(jsonPath("$.friends[0].activity").isEmpty());
    }

    @Test
    void usingTheAppIsOnlineThenLastSeen() throws Exception {
        Instant seen = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        list(bob);
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(true))
                .andExpect(jsonPath("$.friends[0].lastSeenAt").value(seen.toString()));

        clock.advance(Duration.ofSeconds(121));
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(false))
                .andExpect(jsonPath("$.friends[0].lastSeenAt").value(seen.toString()));
    }

    @Test
    void lastSeenIsWrittenAtMostOnceAMinute() throws Exception {
        Instant first = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        list(bob);
        clock.advance(Duration.ofSeconds(59));
        list(bob);
        assertThat(lastSeen()).isEqualTo(first);

        clock.advance(Duration.ofSeconds(2));
        list(bob);
        assertThat(lastSeen()).isEqualTo(clock.instant().truncatedTo(ChronoUnit.SECONDS));
    }

    @Test
    void playingAtAPublicTableNamesIt() throws Exception {
        long table = table("Main Street 1", null);
        seat(table, "ACTIVE");
        list(bob);
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(true))
                .andExpect(jsonPath("$.friends[0].activity.kind").value("PUBLIC"))
                .andExpect(jsonPath("$.friends[0].activity.placeId").value(table))
                .andExpect(jsonPath("$.friends[0].activity.placeName").value("Main Street 1"));
    }

    @Test
    void aPrivateTableIsNeverNamed() throws Exception {
        seat(table("Secret game", id("alice")), "ACTIVE");
        list(bob);
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(true))
                .andExpect(jsonPath("$.friends[0].activity.kind").value("PRIVATE"))
                .andExpect(jsonPath("$.friends[0].activity.placeId").isEmpty())
                .andExpect(jsonPath("$.friends[0].activity.placeName").isEmpty());
    }

    @Test
    void sittingInAfterClosingTheTabIsNotPlaying() throws Exception {
        long table = table("Main Street 1", null);
        seat(table, "ACTIVE");
        friend().andExpect(jsonPath("$.friends[0].activity").isEmpty())
                .andExpect(jsonPath("$.friends[0].online").value(false));

        list(bob);
        friend().andExpect(jsonPath("$.friends[0].activity.kind").value("PUBLIC"));

        // The tab closed: still seated and sitting in, but nothing from them for over 2 minutes.
        clock.advance(Duration.ofSeconds(121));
        friend().andExpect(jsonPath("$.friends[0].activity").isEmpty())
                .andExpect(jsonPath("$.friends[0].online").value(false));
    }

    @Test
    void sittingOutAwayFromTheAppIsNotPlaying() throws Exception {
        long table = table("Main Street 1", null);
        seat(table, "SITTING_OUT");
        friend().andExpect(jsonPath("$.friends[0].activity").isEmpty())
                .andExpect(jsonPath("$.friends[0].online").value(false));

        list(bob);
        friend().andExpect(jsonPath("$.friends[0].activity.kind").value("PUBLIC"));
    }

    @Test
    void practisingAfterClosingTheTabIsNotPlaying() throws Exception {
        jdbc.sql("INSERT INTO server_nodes (node_id, last_seen) VALUES ('presence-test', now())").update();
        jdbc.sql("INSERT INTO practice_tables (user_id, owner_node) VALUES (:u, 'presence-test')")
                .param("u", bobId).update();
        list(bob);
        friend().andExpect(jsonPath("$.friends[0].activity.kind").value("PRACTICE"));

        // The practice table runs on until it's idle for 10 minutes, but the tab is gone.
        clock.advance(Duration.ofSeconds(121));
        friend().andExpect(jsonPath("$.friends[0].activity").isEmpty())
                .andExpect(jsonPath("$.friends[0].online").value(false));
    }

    @Test
    void aClosedTableIsNotPlaying() throws Exception {
        long table = table("Main Street 1", null);
        seat(table, "ACTIVE");
        list(bob);
        jdbc.sql("UPDATE poker_tables SET status = 'CLOSED' WHERE id = :t").param("t", table).update();
        friend().andExpect(jsonPath("$.friends[0].activity").isEmpty());
    }

    @Test
    void practisingOnARunningServer() throws Exception {
        jdbc.sql("INSERT INTO server_nodes (node_id, last_seen) VALUES ('presence-test', now())").update();
        jdbc.sql("INSERT INTO practice_tables (user_id, owner_node) VALUES (:u, 'presence-test')")
                .param("u", bobId).update();
        list(bob);
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(true))
                .andExpect(jsonPath("$.friends[0].activity.kind").value("PRACTICE"));

        // The server stopped: its practice tables are gone.
        jdbc.sql("UPDATE server_nodes SET last_seen = now() - interval '1 hour' WHERE node_id = 'presence-test'")
                .update();
        friend().andExpect(jsonPath("$.friends[0].activity").isEmpty());
    }

    @Test
    void appearOfflineHidesStatusAndStopsLastSeen() throws Exception {
        long table = table("Main Street 1", null);
        seat(table, "ACTIVE");
        list(bob);
        Instant turnedOn = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        appearOffline(true).andExpect(jsonPath("$.appearOffline").value(true));
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(false))
                .andExpect(jsonPath("$.friends[0].activity").isEmpty())
                .andExpect(jsonPath("$.friends[0].lastSeenAt").value(turnedOn.toString()));

        // Still using the app an hour later: friends still see the time it was turned on.
        clock.advance(Duration.ofHours(1));
        list(bob);
        assertThat(lastSeen()).isEqualTo(clock.instant().truncatedTo(ChronoUnit.SECONDS));
        friend().andExpect(jsonPath("$.friends[0].lastSeenAt").value(turnedOn.toString()));

        // Bob still sees Alice.
        list(alice);
        list(bob).andExpect(jsonPath("$.friends[0].online").value(true));

        appearOffline(false).andExpect(jsonPath("$.appearOffline").value(false));
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(true))
                .andExpect(jsonPath("$.friends[0].activity.kind").value("PUBLIC"));
    }

    @Test
    void appearOfflineBeforeEverSeenHasNoLastSeen() throws Exception {
        jdbc.sql("UPDATE users SET appear_offline_since = now() WHERE id = :u").param("u", bobId).update();
        friend()
                .andExpect(jsonPath("$.friends[0].online").value(false))
                .andExpect(jsonPath("$.friends[0].lastSeenAt").isEmpty());
    }

    @Test
    void turningItOnAgainKeepsTheFirstTime() throws Exception {
        appearOffline(true);
        Instant first = since();
        clock.advance(Duration.ofMinutes(5));
        appearOffline(true);
        assertThat(since()).isEqualTo(first);
    }

    @Test
    void appearOfflineNeedsAValue() throws Exception {
        mvc.perform(put("/api/users/me/appear-offline").header("Authorization", "Bearer " + bob)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.appearOffline").exists());
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + bob))
                .andExpect(jsonPath("$.appearOffline").value(false));
    }

    private ResultActions appearOffline(boolean on) throws Exception {
        return mvc.perform(put("/api/users/me/appear-offline").header("Authorization", "Bearer " + bob)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"appearOffline\":" + on + "}"))
                .andExpect(status().isOk());
    }

    private Instant since() {
        return jdbc.sql("SELECT appear_offline_since FROM users WHERE id = :u").param("u", bobId)
                .query(Timestamp.class).single().toInstant();
    }

    private long table(String name, UUID host) {
        return jdbc.sql("""
                INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, ante, min_buy_in, max_buy_in,
                                          host_user_id)
                VALUES (:n, 6, 5, 10, 0, 100, 1000, :h) RETURNING id
                """).param("n", name).param("h", host).query(Long.class).single();
    }

    private void seat(long table, String status) {
        jdbc.sql("""
                INSERT INTO table_seats (table_id, seat_index, user_id, stack, status)
                VALUES (:t, 0, :u, 100, :s)
                """).param("t", table).param("u", bobId).param("s", status).update();
    }

    private Instant lastSeen() {
        return jdbc.sql("SELECT last_seen_at FROM users WHERE id = :u").param("u", bobId)
                .query(Timestamp.class).single().toInstant();
    }

    /** Alice's friends list (she's the one looking). */
    private ResultActions friend() throws Exception {
        return list(alice).andExpect(status().isOk());
    }

    private ResultActions list(String token) throws Exception {
        return mvc.perform(get("/api/friends").header("Authorization", "Bearer " + token));
    }

    private String user(String name) {
        users.saveAndFlush(new UserEntity(name, name + "@example.com", passwordEncoder.encode("secret-pass-1"),
                Avatar.FOX));
        return tokens.issue(users.findAll().stream().filter(u -> u.getUsername().equals(name)).findFirst()
                .orElseThrow());
    }

    private UUID id(String name) {
        return users.findAll().stream().filter(u -> u.getUsername().equals(name)).findFirst().orElseThrow().getId();
    }
}
