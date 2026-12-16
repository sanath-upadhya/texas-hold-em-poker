package io.github.sanathupadhya.migrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class ModuleMigrationsTest {

    private DataSource db;
    private JdbcClient jdbc;

    @BeforeEach
    void freshDatabase() {
        db = TestDatabases.dataSource(TestDatabases.newDatabaseUrl());
        jdbc = JdbcClient.create(db);
    }

    @Test
    void freshDatabaseGetsEveryScriptWithItsOwnHistory() {
        migrations(new ModuleMigrationProperties()).migrate(db);

        assertThat(columns("notes")).containsExactlyInAnyOrder("id", "body", "pinned");
        assertThat(versions("flyway_notes_history")).containsExactly("1", "2");
        assertThat(versions("flyway_tags_history")).containsExactly("1");
    }

    @Test
    void runningAgainChangesNothing() {
        migrations(new ModuleMigrationProperties()).migrate(db);
        jdbc.sql("INSERT INTO notes (body) VALUES ('keep me')").update();

        migrations(new ModuleMigrationProperties()).migrate(db);

        assertThat(versions("flyway_notes_history")).containsExactly("1", "2");
        assertThat(jdbc.sql("SELECT body FROM notes").query(String.class).list()).containsExactly("keep me");
    }

    @Test
    void baselineKeepsTablesTheAppAlreadyMadeAndRunsOnlyLaterScripts() {
        // As the app's own migrations made it before the module had migrations of its own.
        jdbc.sql("CREATE TABLE notes (id BIGSERIAL PRIMARY KEY, body TEXT NOT NULL)").update();
        jdbc.sql("INSERT INTO notes (body) VALUES ('from production')").update();
        ModuleMigrationProperties props = new ModuleMigrationProperties();
        props.getModules().put("notes", baseline("1"));

        migrations(props).migrate(db);

        assertThat(jdbc.sql("SELECT body FROM notes").query(String.class).list()).containsExactly("from production");
        assertThat(columns("notes")).contains("pinned");
        assertThat(jdbc.sql("SELECT type FROM flyway_notes_history WHERE version = '1'").query(String.class).single())
                .isEqualTo("BASELINE");
        assertThat(versions("flyway_notes_history")).containsExactly("2");
        // A module without a baseline still starts from its V1.
        assertThat(versions("flyway_tags_history")).containsExactly("1");

        // Later runs: the baseline setting no longer does anything.
        migrations(props).migrate(db);
        assertThat(versions("flyway_notes_history")).containsExactly("2");
    }

    @Test
    void disabledModulesAreSkipped() {
        ModuleMigrationProperties props = new ModuleMigrationProperties();
        ModuleMigrationProperties.Module off = new ModuleMigrationProperties.Module();
        off.setEnabled(false);
        props.getModules().put("tags", off);

        migrations(props).migrate(db);

        assertThat(tableExists("notes")).isTrue();
        assertThat(tableExists("tags")).isFalse();

        props.setEnabled(false);
        jdbc.sql("DROP TABLE notes, flyway_notes_history").update();
        migrations(props).migrate(db);
        assertThat(tableExists("notes")).isFalse();
    }

    @Test
    void namesMustBeUniqueAndSimple() {
        assertThatThrownBy(() -> new ModuleMigrations(
                List.of(ModuleMigration.of("notes"), ModuleMigration.of("notes")), new ModuleMigrationProperties()))
                .hasMessageContaining("notes");
        assertThatThrownBy(() -> ModuleMigration.of("Notes")).isInstanceOf(IllegalArgumentException.class);
        assertThat(ModuleMigration.of("chat-mutes").table()).isEqualTo("flyway_chat_mutes_history");
    }

    private static ModuleMigrations migrations(ModuleMigrationProperties props) {
        return new ModuleMigrations(List.of(ModuleMigration.of("notes"), ModuleMigration.of("tags")), props);
    }

    private static ModuleMigrationProperties.Module baseline(String version) {
        ModuleMigrationProperties.Module m = new ModuleMigrationProperties.Module();
        m.setBaselineVersion(version);
        return m;
    }

    private List<String> versions(String table) {
        return jdbc.sql("SELECT version FROM " + table + " WHERE success AND type <> 'BASELINE' ORDER BY installed_rank")
                .query(String.class).list();
    }

    private List<String> columns(String table) {
        return jdbc.sql("SELECT column_name FROM information_schema.columns WHERE table_name = :t")
                .param("t", table).query(String.class).list();
    }

    private boolean tableExists(String table) {
        return jdbc.sql("SELECT to_regclass(:t) IS NOT NULL").param("t", table).query(Boolean.class).single();
    }
}
