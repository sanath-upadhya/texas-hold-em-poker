package com.poker.holdem.table;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Server-managed public tables, under {@code app.public-tables}.
 *
 * @param enabled whether this server takes part in managing them (tests turn it off)
 * @param interval how often the managing server checks the tables
 * @param emptyCloseAfter an extra table (beyond a level's minimum) closes after being empty this long
 * @param levels the stake levels
 * @param speeds the clock speeds; every level has tables at each speed, the first is the default
 */
@ConfigurationProperties("app.public-tables")
public record PublicTableProperties(Boolean enabled, Duration interval, Duration emptyCloseAfter, List<Level> levels,
                                    List<Speed> speeds) {

    public PublicTableProperties {
        enabled = enabled == null || enabled;
        interval = interval == null ? Duration.ofSeconds(10) : interval;
        emptyCloseAfter = emptyCloseAfter == null ? Duration.ofMinutes(10) : emptyCloseAfter;
        levels = levels == null ? List.of() : List.copyOf(levels);
        speeds = speeds == null || speeds.isEmpty()
                ? List.of(new Speed("normal", "Normal", null, null))
                : List.copyOf(speeds);
    }

    /** The speed with this id, if there is one. */
    public java.util.Optional<Speed> speed(String id) {
        return speeds.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    /** The default speed (the first one). */
    public Speed defaultSpeed() {
        return speeds.getFirst();
    }

    /**
     * A clock speed for tables.
     *
     * @param id stored with each table ({@code poker_tables.speed}); at most 16 characters
     * @param name shown to players
     * @param actionTimeout time per decision; null for the server default ({@code app.tables})
     * @param timeBank each player's time bank; null for the server default
     */
    public record Speed(String id, String name, Duration actionTimeout, Duration timeBank) {

        public Speed {
            if (id == null || id.isBlank() || id.length() > 16 || name == null || name.isBlank()) {
                throw new IllegalArgumentException("A table speed needs an id (up to 16 characters) and a name");
            }
            if ((actionTimeout != null && actionTimeout.isNegative()) || (timeBank != null && timeBank.isNegative())) {
                throw new IllegalArgumentException("Table speed " + id + " has a negative time");
            }
        }
    }

    /**
     * One stake level: every table at it has these settings.
     *
     * @param id stored with each table ({@code poker_tables.stake_level})
     * @param name the first table's name; later ones get a number ("Main Street 2")
     * @param minTables tables kept open even when empty
     * @param maxTables most tables open at once at this level
     */
    public record Level(String id, String name, int seats, long smallBlind, long bigBlind, long ante,
                        long minBuyIn, long maxBuyIn, Integer minTables, Integer maxTables) {

        public Level {
            minTables = minTables == null ? 1 : minTables;
            maxTables = maxTables == null ? 20 : maxTables;
            if (id == null || id.isBlank() || name == null || name.isBlank()) {
                throw new IllegalArgumentException("A stake level needs an id and a name");
            }
            if (seats < 2 || seats > 10 || smallBlind <= 0 || bigBlind < smallBlind || ante < 0
                    || minBuyIn < bigBlind || maxBuyIn < minBuyIn || minTables < 0 || maxTables < minTables) {
                throw new IllegalArgumentException("Stake level " + id + " has invalid settings");
            }
        }
    }
}
