package com.poker.holdem.chat;

import com.poker.holdem.engine.IllegalActionException;
import io.github.sanathupadhya.chat.ChatRoomAccess;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Who may write in a table's chat: players with a seat at it while it's open. */
@Component
public class TableChatAccess implements ChatRoomAccess {

    private final JdbcClient jdbc;

    public TableChatAccess(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void checkCanWrite(String room, UUID userId) {
        long tableId;
        try {
            tableId = Long.parseLong(room);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("No such table");
        }
        boolean seated = TableChat.hasChat(tableId) && jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
                               WHERE s.table_id = :t AND s.user_id = :u AND t.status = 'OPEN')
                """).param("t", tableId).param("u", userId).query(Boolean.class).single();
        if (!seated) {
            throw new IllegalActionException("Take a seat to chat");
        }
    }
}
