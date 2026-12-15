package com.poker.holdem.friends;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.auth.TokenService;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Friends against a real Postgres: requests, accepting, declining, cancelling, removing, search, limits. */
@TestPropertySource(properties = {"app.friends.max-friends=2", "app.friends.max-waiting-requests=2",
    "app.friends.poll-interval=30s"})
class FriendApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired TokenService tokens;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    private String alice;
    private String bob;
    private String carol;

    @BeforeEach
    void setUp() {
        alice = user("alice", Avatar.FOX);
        bob = user("bob", Avatar.OWL);
        carol = user("carol", Avatar.CAT);
        user("dave", Avatar.BEAR);
    }

    @Test
    void startsEmpty() throws Exception {
        list(alice)
                .andExpect(jsonPath("$.pollSeconds").value(30))
                .andExpect(jsonPath("$.friends", hasSize(0)))
                .andExpect(jsonPath("$.received", hasSize(0)))
                .andExpect(jsonPath("$.sent", hasSize(0)));
    }

    @Test
    void requestThenAccept() throws Exception {
        request(alice, "Bob").andExpect(status().isOk())
                .andExpect(jsonPath("$.sent[0].username").value("bob"))
                .andExpect(jsonPath("$.sent[0].avatar").value("OWL"));
        long id = receivedId(bob);
        list(bob).andExpect(jsonPath("$.received[0].username").value("alice"));

        mvc.perform(post("/api/friends/requests/" + id + "/accept").header("Authorization", bearer(bob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.friends[0].username").value("alice"))
                .andExpect(jsonPath("$.received", hasSize(0)));
        list(alice).andExpect(jsonPath("$.friends[0].username").value("bob"))
                .andExpect(jsonPath("$.friends[0].since").exists())
                .andExpect(jsonPath("$.sent", hasSize(0)));
    }

    @Test
    void askingTwiceChangesNothing() throws Exception {
        request(alice, "bob").andExpect(status().isOk());
        request(alice, "bob").andExpect(status().isOk()).andExpect(jsonPath("$.sent", hasSize(1)));
    }

    @Test
    void askingSomeoneWhoAskedYouMakesYouFriends() throws Exception {
        request(alice, "bob");
        request(bob, "alice").andExpect(status().isOk())
                .andExpect(jsonPath("$.friends[0].username").value("alice"))
                .andExpect(jsonPath("$.received", hasSize(0)));
    }

    @Test
    void cantAskFriendsYourselfOrNobody() throws Exception {
        befriend(alice, bob);
        request(alice, "bob").andExpect(status().isConflict());
        request(alice, "alice").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.username").value("That's you"));
        request(alice, "nobody").andExpect(status().isBadRequest());
    }

    @Test
    void declineIsSilentAndTheyCanAskAgain() throws Exception {
        request(alice, "bob");
        long id = receivedId(bob);
        mvc.perform(post("/api/friends/requests/" + id + "/decline").header("Authorization", bearer(bob)))
                .andExpect(status().isNoContent());
        list(alice).andExpect(jsonPath("$.sent", hasSize(0)));
        request(alice, "bob").andExpect(jsonPath("$.sent", hasSize(1)));
    }

    @Test
    void onlyTheRightPlayerAnswersOrCancels() throws Exception {
        request(alice, "bob");
        long id = receivedId(bob);
        // Alice can't accept her own request, Carol can't touch it, Bob can't cancel it.
        mvc.perform(post("/api/friends/requests/" + id + "/accept").header("Authorization", bearer(alice)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/friends/requests/" + id + "/decline").header("Authorization", bearer(carol)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/friends/requests/" + id).header("Authorization", bearer(bob)))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/friends/requests/" + id).header("Authorization", bearer(alice)))
                .andExpect(status().isNoContent());
        list(bob).andExpect(jsonPath("$.received", hasSize(0)));
    }

    @Test
    void removeIsSilentAndEitherSideCanDoIt() throws Exception {
        befriend(alice, bob);
        mvc.perform(delete("/api/friends/BOB").header("Authorization", bearer(alice)))
                .andExpect(status().isNoContent());
        list(bob).andExpect(jsonPath("$.friends", hasSize(0)));
        mvc.perform(delete("/api/friends/bob").header("Authorization", bearer(alice)))
                .andExpect(status().isNotFound());
    }

    @Test
    void searchShowsHowPlayersStand() throws Exception {
        user("bobby", Avatar.SHARK);
        user("bo", Avatar.FROG);
        befriend(alice, bob);
        request(carol, "alice");
        request(alice, "bobby");

        mvc.perform(get("/api/friends/search").param("q", "BO").header("Authorization", bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value("bo"))
                .andExpect(jsonPath("$[0].relation").value("NONE"))
                .andExpect(jsonPath("$[1].username").value("bob"))
                .andExpect(jsonPath("$[1].relation").value("FRIEND"))
                .andExpect(jsonPath("$[2].username").value("bobby"))
                .andExpect(jsonPath("$[2].relation").value("REQUEST_SENT"));
        mvc.perform(get("/api/friends/search").param("q", "car").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$[0].relation").value("REQUEST_RECEIVED"));
        mvc.perform(get("/api/friends/search").param("q", "al").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/friends/search").param("q", "b").header("Authorization", bearer(alice)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void limits() throws Exception {
        user("erin", Avatar.PANDA);
        request(alice, "bob");
        request(alice, "carol");
        request(alice, "dave").andExpect(status().isConflict());

        accept(bob);
        accept(carol);
        // Two friends is the most here: Alice can't ask anyone, nor accept a request.
        request(alice, "dave").andExpect(status().isConflict());
        String erin = token("erin");
        request(erin, "alice").andExpect(status().isOk());
        mvc.perform(post("/api/friends/requests/" + receivedId(alice) + "/accept")
                        .header("Authorization", bearer(alice)))
                .andExpect(status().isConflict());
    }

    @Test
    void needsALogin() throws Exception {
        mvc.perform(get("/api/friends")).andExpect(status().isUnauthorized());
    }

    @Test
    void deletingAnAccountRemovesItsFriendships() throws Exception {
        befriend(alice, bob);
        request(carol, "alice");
        mvc.perform(post("/api/users/me/delete").header("Authorization", bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"secret-pass-1\"}"))
                .andExpect(status().isNoContent());

        list(bob).andExpect(jsonPath("$.friends", hasSize(0)));
        list(carol).andExpect(jsonPath("$.sent", hasSize(0)));
        assertThat(jdbc.sql("SELECT count(*) FROM friendships").query(Integer.class).single()).isZero();
    }

    private void befriend(String from, String to) throws Exception {
        request(from, username(to));
        accept(to);
    }

    private void accept(String token) throws Exception {
        mvc.perform(post("/api/friends/requests/" + receivedId(token) + "/accept")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    private long receivedId(String token) throws Exception {
        String body = list(token).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.received[0].id")).longValue();
    }

    private ResultActions list(String token) throws Exception {
        return mvc.perform(get("/api/friends").header("Authorization", bearer(token)));
    }

    private ResultActions request(String token, String username) throws Exception {
        return mvc.perform(post("/api/friends/requests").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"" + username + "\"}"));
    }

    private String user(String name, Avatar avatar) {
        users.saveAndFlush(new UserEntity(name, name + "@example.com", passwordEncoder.encode("secret-pass-1"),
                avatar));
        return token(name);
    }

    private String token(String name) {
        return tokens.issue(users.findAll().stream().filter(u -> u.getUsername().equals(name)).findFirst()
                .orElseThrow());
    }

    private String username(String token) {
        if (token.equals(alice)) return "alice";
        if (token.equals(bob)) return "bob";
        if (token.equals(carol)) return "carol";
        throw new IllegalArgumentException();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
