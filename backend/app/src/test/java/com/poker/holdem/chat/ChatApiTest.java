package com.poker.holdem.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.auth.TokenService;
import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.persistence.entity.Avatar;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import com.poker.holdem.support.ApiTestBase;
import io.github.sanathupadhya.chat.ChatMutes;
import io.github.sanathupadhya.webbasics.NotAllowedException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Table chat rules and mutes against a real Postgres (the socket itself is in TableApiTest). */
class ChatApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PokerTableRepository tables;
    @Autowired TokenService tokens;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired TableChat chat;
    @Autowired ChatMutes mutes;

    private String alice;
    private String bob;
    private UUID aliceId;
    private UUID bobId;
    private long tableId;

    @BeforeEach
    void setUp() {
        alice = user("alice", Avatar.FOX);
        bob = user("bob", Avatar.OWL);
        aliceId = id("alice");
        bobId = id("bob");
        tableId = tables.saveAndFlush(new PokerTableEntity("Chat test", 6, 5, 10, 0, 100, 1000)).getId();
        jdbc.sql("INSERT INTO table_seats (table_id, seat_index, user_id, stack) VALUES (:t, 0, :u, 500)")
                .param("t", tableId).param("u", aliceId).update();
    }

    // ---- chat ----

    @Test
    void seatedPlayerChatsAndItShowsInTheHistory() {
        ChatMessage sent = chat.send(tableId, aliceId, "  evening all \n ");
        assertThat(sent.username()).isEqualTo("alice");
        assertThat(sent.avatar()).isEqualTo(Avatar.FOX);
        assertThat(sent.text()).isEqualTo("evening all");

        clock.advance(Duration.ofSeconds(1));
        chat.send(tableId, aliceId, "what the fuck");
        assertThat(chat.recent(tableId)).extracting(ChatMessage::text)
                .containsExactly("evening all", "what the ****");
    }

    @Test
    void onlySeatedPlayersChat() {
        assertThatThrownBy(() -> chat.send(tableId, bobId, "hi"))
                .isInstanceOf(IllegalActionException.class).hasMessage("Take a seat to chat");
    }

    @Test
    void practiceTablesHaveNoChat() {
        assertThatThrownBy(() -> chat.send(-5, aliceId, "hi")).isInstanceOf(IllegalArgumentException.class);
        assertThat(chat.recent(-5)).isEmpty();
    }

    @Test
    void emptyAndTooLongMessagesAreRefused() {
        assertThatThrownBy(() -> chat.send(tableId, aliceId, "  \n "))
                .isInstanceOf(IllegalArgumentException.class);
        int max = chat.properties().maxLength();
        assertThatThrownBy(() -> chat.send(tableId, aliceId, "a".repeat(max + 1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(String.valueOf(max));
        assertThat(chat.send(tableId, aliceId, "😀".repeat(max)).text()).hasSize(max * 2); // counts characters
    }

    @Test
    void writingTooFastIsAskedToSlowDown() {
        int burst = chat.properties().burstMessages();
        for (int i = 0; i < burst; i++) {
            chat.send(tableId, aliceId, "spam " + i);
        }
        assertThatThrownBy(() -> chat.send(tableId, aliceId, "one more"))
                .isInstanceOf(NotAllowedException.class).hasMessageStartingWith("Slow down");
        clock.advance(chat.properties().burstWindow());
        chat.send(tableId, aliceId, "ok now");
    }

    @Test
    void historyIsRecentAndLimited() {
        chat.send(tableId, aliceId, "old one");
        clock.advance(chat.properties().historyWindow().plusMinutes(1));
        assertThat(chat.recent(tableId)).isEmpty();

        int size = chat.properties().historySize();
        for (int i = 0; i <= size; i++) {
            clock.advance(chat.properties().burstWindow());
            chat.send(tableId, aliceId, "line " + i);
        }
        List<ChatMessage> recent = chat.recent(tableId);
        assertThat(recent).hasSize(size);
        assertThat(recent.getFirst().text()).isEqualTo("line 1");
        assertThat(recent.getLast().text()).isEqualTo("line " + size);
    }

    @Test
    void oldMessagesArePurged() {
        chat.send(tableId, aliceId, "keep me a while");
        clock.advance(chat.properties().retention().minusMinutes(1));
        chat.purge();
        assertThat(count()).isEqualTo(1);
        clock.advance(Duration.ofMinutes(2));
        chat.purge();
        assertThat(count()).isZero();
    }

    @Test
    void deletedAccountsShowAsDeletedPlayer() throws Exception {
        chat.send(tableId, aliceId, "bye");
        jdbc.sql("DELETE FROM table_seats WHERE user_id = :u").param("u", aliceId).update();
        mvc.perform(post("/api/users/me/delete").header("Authorization", bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"secret-pass-1\"}"))
                .andExpect(status().isNoContent());
        ChatMessage line = chat.recent(tableId).getFirst();
        assertThat(line.username()).isEqualTo(TableChat.DELETED_PLAYER);
        assertThat(line.avatar()).isNull();
        assertThat(line.text()).isEqualTo("bye");
    }

    // ---- mutes ----

    @Test
    void muteListAndUnmute() throws Exception {
        user("carol", Avatar.CAT);
        mute(alice, "BOB").andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].username").value("bob"))
                .andExpect(jsonPath("$[0].avatar").value("OWL"));
        clock.advance(Duration.ofMinutes(1));
        mute(alice, "carol").andExpect(jsonPath("$[0].username").value("carol"));
        mute(alice, "carol").andExpect(jsonPath("$", hasSize(2))); // again changes nothing
        mvc.perform(get("/api/chat/mutes").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$[*].username").value(org.hamcrest.Matchers.contains("carol", "bob")));
        mvc.perform(get("/api/chat/mutes").header("Authorization", bearer(bob)))
                .andExpect(jsonPath("$", hasSize(0))); // bob isn't told

        mvc.perform(delete("/api/chat/mutes/{u}", "bob").header("Authorization", bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].username").value("carol"));
    }

    @Test
    void cannotMuteYourselfOrNobody() throws Exception {
        mute(alice, "alice").andExpect(status().isBadRequest());
        mute(alice, "nobody-here").andExpect(status().isNotFound());
    }

    @Test
    void searchShowsWhoYouMuted() throws Exception {
        user("bobby", Avatar.BEAR);
        mute(alice, "bobby");
        mvc.perform(get("/api/chat/mutes/search").param("q", "bo").header("Authorization", bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].username").value("bob"))
                .andExpect(jsonPath("$[0].muted").value(false))
                .andExpect(jsonPath("$[1].username").value("bobby"))
                .andExpect(jsonPath("$[1].muted").value(true));
        mvc.perform(get("/api/chat/mutes/search").param("q", "b").header("Authorization", bearer(alice)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mutesGoWithADeletedAccount() throws Exception {
        mute(alice, "bob");
        mute(bob, "alice");
        mvc.perform(post("/api/users/me/delete").header("Authorization", bearer(bob))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"secret-pass-1\"}"))
                .andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT count(*) FROM chat_mutes").query(Integer.class).single()).isZero();
    }

    @Test
    void mutesNeedALogin() throws Exception {
        mvc.perform(get("/api/chat/mutes")).andExpect(status().isUnauthorized());
    }

    // ---- show or hide chat ----

    @Test
    void playerCanTurnTableChatOff() throws Exception {
        mvc.perform(get("/api/users/me").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.showTableChat").value(true));
        mvc.perform(put("/api/users/me/table-chat").header("Authorization", bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"showTableChat\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showTableChat").value(false));
        mvc.perform(get("/api/users/me").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.showTableChat").value(false));
        mvc.perform(put("/api/users/me/table-chat").header("Authorization", bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    private ResultActions mute(String token, String username) throws Exception {
        return mvc.perform(put("/api/chat/mutes/{u}", username).header("Authorization", bearer(token)));
    }

    private int count() {
        return jdbc.sql("SELECT count(*) FROM chat_messages WHERE room = :t").param("t", Long.toString(tableId))
                .query(Integer.class).single();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private String user(String name, Avatar avatar) {
        users.saveAndFlush(new UserEntity(name, name + "@example.com", passwordEncoder.encode("secret-pass-1"),
                avatar));
        return tokens.issue(users.findAll().stream().filter(u -> u.getUsername().equals(name)).findFirst()
                .orElseThrow());
    }

    private UUID id(String name) {
        return users.findAll().stream().filter(u -> u.getUsername().equals(name)).findFirst().orElseThrow().getId();
    }
}
