package com.poker.holdem.table.practice;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Which server runs each player's practice table ({@code practice_tables}). A practice table's id
 * in the API is minus its row's id, so it can't clash with a real table.
 */
@Component
public class PracticeRoutes {

    private final JdbcClient jdbc;

    public PracticeRoutes(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** True for the id of a practice table. */
    public static boolean isPractice(long tableId) {
        return tableId < 0;
    }

    /**
     * Records a new practice table for the user on {@code node}, replacing the user's old one
     * (whose server closes it when it next looks). Returns the new table's id.
     */
    public long create(UUID userId, String node) {
        jdbc.sql("DELETE FROM practice_tables WHERE user_id = :u").param("u", userId).update();
        long id = jdbc.sql("INSERT INTO practice_tables (user_id, owner_node) VALUES (:u, :node) RETURNING id")
                .param("u", userId).param("node", node).query(Long.class).single();
        return -id;
    }

    /** The user's practice table, if they have one. */
    public Optional<Long> tableOf(UUID userId) {
        return jdbc.sql("SELECT id FROM practice_tables WHERE user_id = :u").param("u", userId)
                .query(Long.class).optional().map(id -> -id);
    }

    /** The server running the practice table, if it still exists. */
    public Optional<String> ownerOf(long tableId) {
        return jdbc.sql("SELECT owner_node FROM practice_tables WHERE id = :id").param("id", -tableId)
                .query(String.class).optional();
    }

    /** Of these tables (run by {@code node}), the ones whose row is gone or now names another server. */
    public List<Long> notRoutedTo(String node, List<Long> tableIds) {
        if (tableIds.isEmpty()) {
            return List.of();
        }
        List<Long> routed = jdbc.sql("SELECT id FROM practice_tables WHERE owner_node = :node AND id IN (:ids)")
                .param("node", node).param("ids", tableIds.stream().map(id -> -id).toList())
                .query(Long.class).list().stream().map(id -> -id).toList();
        return tableIds.stream().filter(id -> !routed.contains(id)).toList();
    }

    public void delete(long tableId) {
        jdbc.sql("DELETE FROM practice_tables WHERE id = :id").param("id", -tableId).update();
    }

    /** Forgets every practice table of this server (its tables are gone after a restart). */
    public int deleteAllOf(String node) {
        return jdbc.sql("DELETE FROM practice_tables WHERE owner_node = :node").param("node", node).update();
    }

    /** True if the server has sent a heartbeat within {@code within}. */
    public boolean alive(String node, Duration within) {
        return jdbc.sql("""
                SELECT 1 FROM server_nodes
                WHERE node_id = :node AND last_seen > now() - :ms * interval '1 millisecond'
                """)
                .param("node", node).param("ms", within.toMillis()).query(Integer.class).optional().isPresent();
    }
}
