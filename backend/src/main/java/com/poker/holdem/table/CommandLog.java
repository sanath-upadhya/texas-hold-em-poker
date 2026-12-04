package com.poker.holdem.table;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code table_commands} table: the running hand's commands, for recovery. */
@Repository
public class CommandLog {

    private final JdbcClient jdbc;

    public CommandLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void append(long tableId, int handNumber, int sequence, LoggedCommand command) {
        jdbc.sql("""
                INSERT INTO table_commands (table_id, hand_number, sequence, command)
                VALUES (:table, :hand, :seq, CAST(:command AS jsonb))
                """)
                .param("table", tableId)
                .param("hand", handNumber)
                .param("seq", sequence)
                .param("command", command.toJson())
                .update();
    }

    /** The commands of the latest logged hand at the table, in order; empty if none. */
    public List<LoggedCommand> currentHand(long tableId) {
        return jdbc.sql("""
                SELECT command::text FROM table_commands
                WHERE table_id = :table
                  AND hand_number = (SELECT max(hand_number) FROM table_commands WHERE table_id = :table)
                ORDER BY sequence
                """)
                .param("table", tableId)
                .query(String.class)
                .list()
                .stream()
                .map(LoggedCommand::fromJson)
                .toList();
    }

    public void clear(long tableId) {
        jdbc.sql("DELETE FROM table_commands WHERE table_id = :table").param("table", tableId).update();
    }
}
