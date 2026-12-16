package io.github.sanathupadhya.migrations;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs each {@link ModuleMigration} with its own Flyway, in order. */
public class ModuleMigrations {

    private static final Logger log = LoggerFactory.getLogger(ModuleMigrations.class);

    private final List<ModuleMigration> modules;
    private final ModuleMigrationProperties props;

    public ModuleMigrations(List<ModuleMigration> modules, ModuleMigrationProperties props) {
        Set<String> names = new HashSet<>();
        for (ModuleMigration m : modules) {
            if (!names.add(m.name())) {
                throw new IllegalStateException("Two module migrations are called " + m.name());
            }
        }
        this.modules = List.copyOf(modules);
        this.props = props;
    }

    public List<ModuleMigration> modules() {
        return modules;
    }

    /** Brings every enabled module up to date on this database. */
    public void migrate(DataSource dataSource) {
        if (!props.isEnabled()) {
            return;
        }
        for (ModuleMigration module : modules) {
            ModuleMigrationProperties.Module settings = props.module(module.name());
            if (!settings.isEnabled()) {
                log.info("Module migrations skipped: module={} reason=disabled", module.name());
                continue;
            }
            MigrateResult result = flyway(module, settings, dataSource).migrate();
            log.info("Module migrations done: module={} applied={} version={}", module.name(),
                    result.migrationsExecuted, result.targetSchemaVersion == null ? "-" : result.targetSchemaVersion);
        }
    }

    static Flyway flyway(ModuleMigration module, ModuleMigrationProperties.Module settings, DataSource dataSource) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .locations(module.locations().toArray(String[]::new))
                .table(module.table())
                .validateMigrationNaming(true);
        // A module's history table starts out missing in a schema that already has the app's (and
        // other modules') tables, which Flyway refuses unless told where the history starts. So it
        // always starts at the baseline: 0 (run every script) unless the host says the database
        // already has the module's tables up to some version. This only acts while the module's
        // history table doesn't exist yet; afterwards the setting changes nothing.
        String baseline = settings.getBaselineVersion();
        boolean given = baseline != null && !baseline.isBlank();
        config.baselineOnMigrate(true)
                .baselineVersion(given ? baseline.strip() : "0")
                .baselineDescription(given ? "Tables already made by the app migrations" : "Module history starts");
        return config.load();
    }
}
