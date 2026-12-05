package com.poker.holdem.table;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Private tables, under {@code app.private-tables}.
 *
 * @param emptyCloseAfter a private table closes after nobody has sat there for this long
 * @param minSeats fewest seats a host can pick
 * @param maxSeats most seats a host can pick
 * @param inviteExpiry an invite by username lapses after this long unanswered
 * @param maxWaitingInvites most unanswered invites a table can have at once
 * @param invitePollInterval how often the app checks for new invites (sent to the app)
 */
@ConfigurationProperties("app.private-tables")
public record PrivateTableProperties(Duration emptyCloseAfter, Integer minSeats, Integer maxSeats,
                                     Duration inviteExpiry, Integer maxWaitingInvites, Duration invitePollInterval) {

    public PrivateTableProperties {
        emptyCloseAfter = emptyCloseAfter == null ? Duration.ofMinutes(30) : emptyCloseAfter;
        minSeats = minSeats == null ? 2 : minSeats;
        maxSeats = maxSeats == null ? 9 : maxSeats;
        inviteExpiry = inviteExpiry == null ? Duration.ofHours(24) : inviteExpiry;
        maxWaitingInvites = maxWaitingInvites == null ? 20 : maxWaitingInvites;
        invitePollInterval = invitePollInterval == null ? Duration.ofSeconds(30) : invitePollInterval;
        if (minSeats < 2 || maxSeats > 10 || maxSeats < minSeats) {
            throw new IllegalArgumentException("app.private-tables: seats must be within 2 to 10");
        }
        if (maxWaitingInvites < 1 || invitePollInterval.toSeconds() < 1) {
            throw new IllegalArgumentException(
                    "app.private-tables: max-waiting-invites and invite-poll-interval must be positive");
        }
    }

    public static PrivateTableProperties defaults() {
        return new PrivateTableProperties(null, null, null, null, null, null);
    }
}
