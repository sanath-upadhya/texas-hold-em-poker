package com.poker.holdem.logging;

import com.poker.holdem.metrics.AppMetrics;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Log lines for games (logger {@code holdem.game}). The game engine doesn't exist yet: it should
 * call these when tables open and close and when hands start and finish, so that games show up
 * in the log next to sign-ups, logins and requests.
 */
@Component
public class GameEventLog {

    private static final Logger log = LoggerFactory.getLogger("holdem.game");

    public void tableOpened(long tableId, String name, long smallBlind, long bigBlind, int seats) {
        log.info("Table opened: table={} name=\"{}\" blinds={}/{} seats={}",
                tableId, name, smallBlind, bigBlind, seats);
    }

    public void tableClosed(long tableId) {
        log.info("Table closed: table={}", tableId);
    }

    public void playerSeated(long tableId, int seat, String username, long buyIn) {
        log.info("Player seated: table={} seat={} user={} buyIn={}", tableId, seat, username, buyIn);
    }

    public void playerLeft(long tableId, int seat, String username, long chips) {
        log.info("Player left: table={} seat={} user={} chips={}", tableId, seat, username, chips);
    }

    public void handStarted(long tableId, int handNumber, List<String> players) {
        log.info("Hand started: table={} hand={} players={}", tableId, handNumber, players);
    }

    /** {@code winners} are "username +amount" entries; {@code board} is card codes, e.g. "AsKd7h2c9s". */
    public void handFinished(long tableId, int handNumber, long pot, String board, List<String> winners) {
        AppMetrics.handFinished("table");
        log.info("Hand finished: table={} hand={} pot={} board={} winners={}",
                tableId, handNumber, pot, board.isEmpty() ? "-" : board, winners);
    }
}
