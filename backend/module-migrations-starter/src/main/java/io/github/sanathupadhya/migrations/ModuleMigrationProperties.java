package io.github.sanathupadhya.migrations;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Host settings for module migrations, {@code module-migrations.*}.
 *
 * <pre>
 * module-migrations:
 *   modules:
 *     friends:
 *       baseline-version: 1   # this database already has the module's V1 (made by the app's own migrations)
 * </pre>
 */
@ConfigurationProperties("module-migrations")
public class ModuleMigrationProperties {

    /** Run the modules' migrations at all. */
    private boolean enabled = true;

    /** Per module, by {@link ModuleMigration#name()}. */
    private Map<String, Module> modules = new LinkedHashMap<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Map<String, Module> getModules() {
        return modules;
    }

    public void setModules(Map<String, Module> modules) {
        this.modules = modules;
    }

    public Module module(String name) {
        return modules.getOrDefault(name, new Module());
    }

    public static class Module {

        /** Run this module's migrations. */
        private boolean enabled = true;

        /**
         * For a database that already has this module's tables (made before the module had its own
         * migrations): the version it is already at. The first time, the module's history starts at
         * this version and only later scripts run; afterwards it changes nothing. Leave empty for a
         * project whose database never had them.
         */
        private String baselineVersion;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBaselineVersion() {
            return baselineVersion;
        }

        public void setBaselineVersion(String baselineVersion) {
            this.baselineVersion = baselineVersion;
        }
    }
}
