package com.poker.holdem.user;

import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The game's {@link UserDirectory}: reads the {@code users} table for feature modules. */
@Component
public class JdbcUserDirectory implements UserDirectory {

    private static final String COLUMNS = "id, username, avatar, deleted_at IS NOT NULL AS deleted,"
            + " locked_at IS NOT NULL AS locked";

    private final JdbcClient jdbc;

    public JdbcUserDirectory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DirectoryUser> findByUsername(String username) {
        String name = username == null ? "" : username.strip();
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE lower(username) = lower(:n) AND deleted_at IS NULL")
                .param("n", name).query(JdbcUserDirectory::row).optional();
    }

    @Override
    public Map<UUID, DirectoryUser> findAllById(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE id IN (:ids)")
                .param("ids", Set.copyOf(ids)).query(JdbcUserDirectory::row).list().stream()
                .collect(Collectors.toMap(DirectoryUser::id, Function.identity()));
    }

    @Override
    public List<DirectoryUser> search(String prefix, int limit, Set<UUID> excluding) {
        String q = prefix == null ? "" : prefix.strip().toLowerCase(Locale.ROOT);
        String like = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        // An impossible id keeps "NOT IN" valid when nothing is excluded.
        Set<UUID> skip = excluding.isEmpty() ? Set.of(new UUID(0, 0)) : excluding;
        return jdbc.sql("SELECT " + COLUMNS + """
                 FROM users
                WHERE lower(username) LIKE :like AND deleted_at IS NULL AND id NOT IN (:skip)
                ORDER BY (lower(username) = :q) DESC, length(username), lower(username)
                LIMIT :limit
                """).param("like", like).param("q", q).param("skip", skip).param("limit", limit)
                .query(JdbcUserDirectory::row).list();
    }

    private static DirectoryUser row(ResultSet rs, int i) throws SQLException {
        return new DirectoryUser(rs.getObject("id", UUID.class), rs.getString("username"), rs.getString("avatar"),
                rs.getBoolean("deleted"), rs.getBoolean("locked"));
    }
}
