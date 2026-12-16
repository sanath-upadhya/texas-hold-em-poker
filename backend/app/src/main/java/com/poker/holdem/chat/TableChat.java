package com.poker.holdem.chat;

import com.poker.holdem.persistence.entity.Avatar;
import io.github.sanathupadhya.chat.Chat;
import io.github.sanathupadhya.chat.ChatProperties;
import io.github.sanathupadhya.users.DirectoryUser;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Table chat on chat-starter's {@link Chat}: each public or private table is a room named by its
 * id. Players seated there write ({@link TableChatAccess} checks the seat); everyone who watches
 * the table reads, and on opening it gets the latest few ({@link #recent}). Practice tables have
 * no chat. The starter masks swear words, slows down fast writers and deletes old messages.
 *
 * <p>Delivery is the caller's: the table socket publishes the result to the table's watchers.
 * Who someone muted (the starter's {@code ChatMutes}) is filtered by the app, so chat is the same
 * for everyone.
 */
@Service
public class TableChat {

    public static final String DELETED_PLAYER = DirectoryUser.DELETED_NAME;

    private final Chat chat;

    public TableChat(Chat chat) {
        this.chat = chat;
    }

    public ChatProperties properties() {
        return chat.properties();
    }

    /** Whether a table has chat at all (practice tables, with negative ids, don't). */
    public static boolean hasChat(long tableId) {
        return tableId > 0;
    }

    /** The chat room of a table. */
    static String room(long tableId) {
        return Long.toString(tableId);
    }

    /**
     * Stores a message from a player seated at the table and returns it as everyone sees it.
     *
     * @throws IllegalArgumentException if the text is empty, too long, or the table has no chat
     * @throws com.poker.holdem.engine.IllegalActionException if the player isn't seated there
     * @throws io.github.sanathupadhya.webbasics.NotAllowedException if the player writes too fast
     */
    public ChatMessage send(long tableId, UUID userId, String text) {
        if (!hasChat(tableId)) {
            throw new IllegalArgumentException("Practice tables have no chat");
        }
        return of(tableId, chat.send(room(tableId), userId, text));
    }

    /** The latest messages at a table (up to {@code historySize}, within {@code historyWindow}), oldest first. */
    public List<ChatMessage> recent(long tableId) {
        if (!hasChat(tableId)) {
            return List.of();
        }
        return chat.recent(room(tableId)).stream().map(m -> of(tableId, m)).toList();
    }

    /** Deletes messages older than {@code retention} (the starter also does it every hour). */
    public void purge() {
        chat.purge();
    }

    private static ChatMessage of(long tableId, io.github.sanathupadhya.chat.ChatMessage m) {
        return new ChatMessage(m.id(), tableId, m.username(), avatar(m.avatar()), m.text(), m.sentAt());
    }

    static Avatar avatar(String value) {
        return value == null ? null : Avatar.valueOf(value);
    }
}
