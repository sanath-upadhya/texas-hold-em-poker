package com.poker.holdem.table.practice;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.table.TableActor;
import com.poker.holdem.table.bots.Coach;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The coach for the person at one practice table: on their turn a {@link Coach.Hint}, after
 * their move a {@link Coach.Note} on it (kept until their next move replaces it). Fed every
 * change of the table on its thread, before the change is published, so the published state
 * already carries the new hint. Readers on other threads see the latest through volatile fields.
 */
public final class CoachSession {

    private static final Logger log = LoggerFactory.getLogger(CoachSession.class);
    /** A hint taking longer than this is logged: it holds up the table. */
    private static final long SLOW_MS = 150;

    /** What the app shows: whether the coach is on, the hint for this turn and the note on the last move. */
    public record State(boolean on, Coach.Hint hint, Coach.Note note) {}

    private final long tableId;
    private final String playerId;
    private final Coach coach;
    private volatile State state;
    /** The decision the current hint is for, so a change that isn't a new decision keeps it. */
    private String hintFor;

    CoachSession(long tableId, String playerId, long bigBlind, boolean on) {
        this.tableId = tableId;
        this.playerId = playerId;
        this.coach = new Coach(bigBlind);
        this.state = new State(on, null, null);
    }

    State state() {
        return state;
    }

    /** On the table's thread: turns the coach on or off, with a hint at once if it's their turn. */
    void setOn(boolean on, TableView view) {
        State s = state;
        state = new State(on, null, on ? s.note() : null);
        hintFor = null;
        if (on) {
            adviseIfTheirTurn(view);
        }
    }

    /** On the table's thread, for every change: grades their move and advises on their turn. */
    void observe(TableActor.Update update) {
        TableView view = update.viewFor(playerId);
        int seat = view.seats().stream().filter(s -> s.playerId().equals(playerId))
                .mapToInt(TableView.SeatView::seat).findFirst().orElse(-1);
        for (TableEvent event : update.events()) {
            if (event instanceof TableEvent.ActionTaken taken && taken.seat() == seat) {
                graded(taken);
            } else if (event instanceof TableEvent.HandStarted) {
                State s = state;
                if (s.hint() != null) {
                    state = new State(s.on(), null, s.note());
                }
                hintFor = null;
            }
        }
        adviseIfTheirTurn(view);
    }

    private void graded(TableEvent.ActionTaken taken) {
        State s = state;
        Coach.Hint hint = s.hint();
        hintFor = null;
        if (!s.on() || hint == null) {
            state = new State(s.on(), null, s.note());
            return;
        }
        Coach.Note note = coach.grade(hint, taken.type(), taken.added(), taken.streetBet());
        state = new State(true, null, note);
        AppMetrics.coachVerdict(note.verdict().name());
    }

    private void adviseIfTheirTurn(TableView view) {
        State s = state;
        LegalActions legal = view.legalActions().orElse(null);
        if (!s.on() || legal == null || view.toActSeat() != legal.seat()) {
            return;
        }
        String decision = view.handNumber() + "/" + view.board().size() + "/" + view.currentBet() + "/"
                + view.potTotal();
        if (decision.equals(hintFor)) {
            return;
        }
        long started = System.nanoTime();
        try {
            Coach.Hint hint = coach.advise(view, legal);
            hintFor = decision;
            // The note on the last move stays until the next move replaces it, so a quick reply
            // from the bots doesn't hide it.
            state = new State(true, hint, s.note());
        } catch (RuntimeException e) {
            log.warn("Coach hint failed: table={} hand={} error={}", tableId, view.handNumber(), e.toString());
            return;
        }
        long ms = (System.nanoTime() - started) / 1_000_000;
        AppMetrics.coachHint(ms);
        if (ms > SLOW_MS) {
            log.info("Coach hint slow: table={} hand={} ms={}", tableId, view.handNumber(), ms);
        }
    }
}
