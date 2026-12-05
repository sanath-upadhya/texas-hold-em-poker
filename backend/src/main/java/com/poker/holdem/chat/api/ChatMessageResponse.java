package com.poker.holdem.chat.api;

import com.poker.holdem.chat.ChatMessage;
import com.poker.holdem.persistence.entity.Avatar;
import java.time.Instant;

/**
 * One line of table chat, as the table socket sends it ({@code chat} and {@code chatHistory}
 * messages). {@code avatar} is null for a deleted account ("Deleted player").
 */
public record ChatMessageResponse(long id, long tableId, String username, Avatar avatar, String text,
                                  Instant sentAt) {

    public static ChatMessageResponse of(ChatMessage m) {
        return new ChatMessageResponse(m.id(), m.tableId(), m.username(), m.avatar(), m.text(), m.sentAt());
    }
}
