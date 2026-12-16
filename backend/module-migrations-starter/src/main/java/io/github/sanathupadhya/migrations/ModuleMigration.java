package io.github.sanathupadhya.migrations;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One feature module's own database migrations. A module declares it as a bean; the starter runs
 * it with its own Flyway history table right after the app's own migrations, so the module's
 * version numbers ({@code V1__}, {@code V2__}) never clash with the app's or another module's.
 *
 * <p>Keep the scripts out of {@code db/migration}: the app's Flyway reads that folder and every
 * folder under it. {@link #of(String)} uses {@code classpath:db/modules/<name>}.
 *
 * @param name a short lower-case name ({@code friends}), also used in settings and logs
 * @param locations where the scripts are
 * @param table the module's Flyway history table
 */
public record ModuleMigration(String name, List<String> locations, String table) {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]*");

    public ModuleMigration {
        Objects.requireNonNull(name, "name");
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Module name must be lower case letters, digits and dashes: " + name);
        }
        locations = List.copyOf(locations);
        if (locations.isEmpty()) {
            throw new IllegalArgumentException("Module " + name + " has no migration locations");
        }
        Objects.requireNonNull(table, "table");
    }

    /** Scripts in {@code classpath:db/modules/<name>}, history in {@code flyway_<name>_history}. */
    public static ModuleMigration of(String name) {
        return new ModuleMigration(name, List.of("classpath:db/modules/" + name),
                "flyway_" + name.replace('-', '_') + "_history");
    }
}
