package com.poker.holdem.table;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Private tables, under {@code app.private-tables}.
 *
 * @param emptyCloseAfter a private table closes after nobody has sat there for this long
 * @param minSeats fewest seats a host can pick
 * @param maxSeats most seats a host can pick
 */
@ConfigurationProperties("app.private-tables")
public record PrivateTableProperties(Duration emptyCloseAfter, Integer minSeats, Integer maxSeats) {

    public PrivateTableProperties {
        emptyCloseAfter = emptyCloseAfter == null ? Duration.ofMinutes(30) : emptyCloseAfter;
        minSeats = minSeats == null ? 2 : minSeats;
        maxSeats = maxSeats == null ? 9 : maxSeats;
        if (minSeats < 2 || maxSeats > 10 || maxSeats < minSeats) {
            throw new IllegalArgumentException("app.private-tables: seats must be within 2 to 10");
        }
    }

    public static PrivateTableProperties defaults() {
        return new PrivateTableProperties(null, null, null);
    }
}
