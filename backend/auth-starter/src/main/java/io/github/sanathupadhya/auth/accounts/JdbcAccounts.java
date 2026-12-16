package io.github.sanathupadhya.auth.accounts;

import io.github.sanathupadhya.auth.AccountRegistry;
import io.github.sanathupadhya.auth.AuthAccount;
import io.github.sanathupadhya.auth.AuthAccounts;
import io.github.sanathupadhya.auth.NewAccount;
import io.github.sanathupadhya.users.DirectoryUser;
import io.github.sanathupadhya.users.UserDirectory;
import io.github.sanathupadhya.webbasics.ConflictException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The starter's own accounts, for an app that has none: the {@code users} table (module migration
 * {@code auth-accounts}) as {@link AuthAccounts}, {@link AccountRegistry} and {@link UserDirectory}.
 * New accounts get the role {@code USER} (authority {@code ROLE_USER}); change {@code users.role}
 * to give someone another. A row with {@code locked_at} can't sign in, one with {@code deleted_at}
 * is gone for sign-in and shows as "Deleted player".
 */
public class JdbcAccounts implements AuthAccounts, AccountRegistry, UserDirectory {

    private static final String COLUMNS = "id, username, password_hash, role, avatar, locked_at, deleted_at";

    private final JdbcClient jdbc;

    public JdbcAccounts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private record Row(UUID id, String username, String passwordHash, String role, String avatar, boolean locked,
                       boolean deleted) {

        AuthAccount account() {
            return new AuthAccount(id.toString(), username, passwordHash, locked);
        }

        DirectoryUser user() {
            return new DirectoryUser(id, username, avatar, deleted, locked);
        }
    }

    @Override
    public Optional<AuthAccount> findByLogin(String login) {
        String column = login.contains("@") ? "email" : "username";
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE lower(" + column + ") = lower(:login) "
                        + "AND deleted_at IS NULL")
                .param("login", login.trim()).query(JdbcAccounts::row).optional().map(Row::account);
    }

    @Override
    public Optional<Collection<? extends GrantedAuthority>> authoritiesIfActive(String accountId) {
        return parse(accountId).flatMap(this::live).filter(r -> !r.locked())
                .map(r -> List.of(new SimpleGrantedAuthority("ROLE_" + r.role())));
    }

    @Override
    public void ensureAvailable(String username, String email) {
        if (exists("username", username)) {
            throw new ConflictException("username", "Username is already taken");
        }
        if (exists("email", email)) {
            throw new ConflictException("email", "Email is already registered");
        }
    }

    @Override
    public AuthAccount create(NewAccount account) {
        ensureAvailable(account.username(), account.email());
        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("""
                    INSERT INTO users (id, username, email, password_hash)
                    VALUES (:id, :username, :email, :hash)""")
                    .param("id", id).param("username", account.username()).param("email", account.email())
                    .param("hash", account.passwordHash()).update();
        } catch (DuplicateKeyException e) {
            // Someone else signed up with the name or address a moment ago.
            throw new ConflictException("username", "Username or email is already taken");
        }
        return new AuthAccount(id.toString(), account.username(), account.passwordHash(), false);
    }

    @Override
    public Optional<AuthAccount> findById(String accountId) {
        return parse(accountId).flatMap(this::live).map(Row::account);
    }

    @Override
    public void changePassword(String accountId, String passwordHash) {
        jdbc.sql("UPDATE users SET password_hash = :hash WHERE id = :id")
                .param("hash", passwordHash).param("id", UUID.fromString(accountId)).update();
    }

    @Override
    public Optional<DirectoryUser> findByUsername(String username) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE lower(username) = lower(:name) AND deleted_at IS NULL")
                .param("name", username.trim()).query(JdbcAccounts::row).optional().map(Row::user);
    }

    @Override
    public Map<UUID, DirectoryUser> findAllById(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, DirectoryUser> found = new LinkedHashMap<>();
        jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE id IN (:ids)").param("ids", ids)
                .query(JdbcAccounts::row).list().forEach(r -> found.put(r.id(), r.user()));
        return found;
    }

    @Override
    public List<DirectoryUser> search(String prefix, int limit, Set<UUID> excluding) {
        String p = prefix.trim().toLowerCase(java.util.Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        if (p.isEmpty() || limit < 1) {
            return List.of();
        }
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE lower(username) LIKE :p || '%' "
                        + "AND deleted_at IS NULL "
                        + "ORDER BY lower(username) = :exact DESC, length(username), lower(username) LIMIT :limit")
                .param("p", p).param("exact", prefix.trim().toLowerCase(java.util.Locale.ROOT))
                .param("limit", limit + excluding.size())
                .query(JdbcAccounts::row).list().stream()
                .filter(r -> !excluding.contains(r.id())).limit(limit).map(Row::user).toList();
    }

    private Optional<Row> live(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE id = :id AND deleted_at IS NULL")
                .param("id", id).query(JdbcAccounts::row).optional();
    }

    private boolean exists(String column, String value) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE lower(" + column + ") = lower(:v))")
                .param("v", value.trim()).query(Boolean.class).single();
    }

    private static Optional<UUID> parse(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("username"), rs.getString("password_hash"),
                rs.getString("role"), rs.getString("avatar"), rs.getTimestamp("locked_at") != null,
                rs.getTimestamp("deleted_at") != null);
    }
}
