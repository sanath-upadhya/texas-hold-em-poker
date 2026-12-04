package com.poker.holdem.table.api;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.table.PublicTables;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Play: finds the player a table at a stake level and speed ({@link PublicTables#tableFor}) and
 * deals them in, buying in with the level's maximum (or their whole balance when less) at a
 * free seat. Someone else can take the seat first, so it tries a few seats and tables.
 */
@Component
public class PlayDealer {

    private static final Logger log = LoggerFactory.getLogger(PlayDealer.class);
    private static final int ATTEMPTS = 4;

    private final PublicTables publicTables;
    private final TableGateway gateway;

    public PlayDealer(PublicTables publicTables, TableGateway gateway) {
        this.publicTables = publicTables;
        this.gateway = gateway;
    }

    /** The table the player now sits at (or already sat at). */
    public long play(String levelId, String speed, UUID userId) {
        long buyIn = publicTables.buyIn(levelId, userId);
        IllegalActionException last = null;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            long tableId = publicTables.tableFor(levelId, speed, userId);
            if (publicTables.seatedAt(tableId, userId)) {
                return tableId;
            }
            List<Integer> free = new ArrayList<>(publicTables.freeSeats(tableId));
            Collections.shuffle(free);
            for (int seat : free.subList(0, Math.min(2, free.size()))) {
                try {
                    gateway.sitDown(tableId, userId, seat, buyIn);
                    log.info("Player dealt in by Play: table={} seat={} level={} buyIn={}", tableId, seat, levelId,
                            buyIn);
                    return tableId;
                } catch (IllegalActionException e) {
                    if (!e.getMessage().contains("is taken")) {
                        throw e;
                    }
                    last = e;
                }
            }
        }
        throw last != null ? new IllegalActionException("Every seat filled up as we looked. Try again.")
                : new IllegalActionException("Every table at these stakes is full. Try again soon.");
    }
}
