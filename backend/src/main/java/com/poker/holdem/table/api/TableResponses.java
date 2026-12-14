package com.poker.holdem.table.api;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.Card;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.table.PublicTableProperties;
import com.poker.holdem.table.TableRuntimeProperties;
import com.poker.holdem.table.TableService;
import com.poker.holdem.table.TurnClock;
import com.poker.holdem.table.bots.Coach;
import com.poker.holdem.table.practice.CoachSession;
import com.poker.holdem.table.practice.PracticeRoutes;
import com.poker.holdem.table.practice.PracticeTables;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.springframework.stereotype.Component;

/** Turns engine views and events into what the API and the WebSocket send. */
@Component
public class TableResponses {

    private final TableService tables;
    private final Clock clock;
    private final PublicTableProperties publicTables;
    private final TableRuntimeProperties runtime;
    private final PracticeTables practice;

    public TableResponses(TableService tables, Clock clock, PublicTableProperties publicTables,
                          TableRuntimeProperties runtime, PracticeTables practice) {
        this.tables = tables;
        this.practice = practice;
        this.clock = clock;
        this.publicTables = publicTables;
        this.runtime = runtime;
    }

    public TableSpeedResponse speed(PublicTableProperties.Speed s) {
        TableRuntimeProperties timing = runtime.withClock(
                s.actionTimeout() == null ? null : s.actionTimeout().toMillis(),
                s.timeBank() == null ? null : s.timeBank().toMillis());
        return new TableSpeedResponse(s.id(), s.name(), timing.actionTimeout().toSeconds(),
                timing.timeBank().toSeconds());
    }

    /** The speed's name for players, or the id with a capital letter if no speed has it. */
    private String speedName(String speedId) {
        return publicTables.speed(speedId).map(PublicTableProperties.Speed::name)
                .orElseGet(() -> speedId.isEmpty() ? speedId
                        : Character.toUpperCase(speedId.charAt(0)) + speedId.substring(1));
    }

    public TableSummaryResponse summary(TableService.TableSummary t) {
        PokerTableEntity i = t.info();
        return new TableSummaryResponse(i.getId(), i.getName(), i.getSmallBlind(), i.getBigBlind(), i.getAnte(),
                i.getMinBuyIn(), i.getMaxBuyIn(), i.getMaxSeats(), t.players(), i.getSpeed(),
                tables.clockOf(i).actionTimeout().toSeconds(), tables.clockOf(i).timeBank().toSeconds());
    }

    public TableStateResponse state(long tableId, TableView view, String viewerId, TurnClock turnClock) {
        if (PracticeRoutes.isPractice(tableId)) {
            return practiceState(tableId, view, viewerId, turnClock);
        }
        PokerTableEntity info = tables.info(tableId);
        int yourSeat = -1;
        List<SeatResponse> seats = new java.util.ArrayList<>();
        for (TableView.SeatView s : view.seats()) {
            if (s.playerId().equals(viewerId)) {
                yourSeat = s.seat();
            }
            seats.add(seat(s, tables.avatarOf(s.playerId())));
        }
        LegalActionsResponse legal = legal(view);
        return new TableStateResponse(tableId, info.getName(), info.getSmallBlind(), info.getBigBlind(),
                info.getMaxSeats(), view.handNumber(), view.buttonSeat(),
                view.street() == null ? "WAITING" : view.street().name(), codes(view.board()), view.potTotal(),
                view.currentBet(), view.toActSeat(), yourSeat, seats, legal, actionClock(turnClock), info.getSpeed(),
                speedName(info.getSpeed()), tables.clockOf(info).actionTimeout().toSeconds(),
                tables.clockOf(info).timeBank().toSeconds(), view.canShowCards(), false, info.isPrivateTable(), null);
    }

    private TableStateResponse practiceState(long tableId, TableView view, String viewerId, TurnClock turnClock) {
        PracticeTables.Settings s = practice.settings(tableId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Practice table " + tableId + " is not running here"));
        int yourSeat = -1;
        List<SeatResponse> seats = new java.util.ArrayList<>();
        for (TableView.SeatView seat : view.seats()) {
            if (seat.playerId().equals(viewerId)) {
                yourSeat = seat.seat();
            }
            seats.add(seat(seat, practice.avatarOf(tableId, seat.playerId())));
        }
        return new TableStateResponse(tableId, s.name(), s.smallBlind(), s.bigBlind(), s.maxSeats(),
                view.handNumber(), view.buttonSeat(), view.street() == null ? "WAITING" : view.street().name(),
                codes(view.board()), view.potTotal(), view.currentBet(), view.toActSeat(), yourSeat, seats,
                legal(view), actionClock(turnClock), s.speed(), s.speedName(), s.clock().actionTimeout().toSeconds(),
                s.clock().timeBank().toSeconds(), view.canShowCards(), true, false,
                practice.coach(tableId, viewerId).map(c -> coach(c, view)).orElse(null));
    }

    private static CoachResponse coach(CoachSession.State c, TableView view) {
        Coach.Hint h = c.hint();
        CoachHintResponse hint = null;
        if (h != null) {
            List<CoachReadResponse> reads = h.reads().stream()
                    .map(r -> new CoachReadResponse(r.seat(), view.seats().stream()
                            .filter(s -> s.seat() == r.seat()).map(TableView.SeatView::name).findFirst().orElse(""),
                            r.topPercent()))
                    .toList();
            hint = new CoachHintResponse(h.handNumber(), streetName(h.street()), h.winPercent(), h.neededPercent(),
                    h.move(), h.amount(), h.reason(), h.made(), h.draw(), h.startingTopPercent(), h.opponents(),
                    h.pot(), h.callAmount(), reads);
        }
        Coach.Note n = c.note();
        CoachNoteResponse note = n == null ? null : new CoachNoteResponse(n.handNumber(), streetName(n.street()),
                n.played(), n.amount(), n.suggested(), n.suggestedAmount(), n.verdict(), n.cost(),
                (int) Math.round(n.equity() * 100), (int) Math.round(n.needed() * 100));
        return new CoachResponse(c.on(), hint, note);
    }

    private static String streetName(com.poker.holdem.model.BettingRound street) {
        return street == null ? "WAITING" : street.name();
    }

    private static SeatResponse seat(TableView.SeatView s, com.poker.holdem.persistence.entity.Avatar avatar) {
        return new SeatResponse(s.seat(), s.playerId(), s.name(), avatar, s.stack(), s.sittingOut(),
                s.status() == null ? "NOT_IN_HAND" : s.status().name(), s.streetBet(), codes(s.holeCards()));
    }

    private static LegalActionsResponse legal(TableView view) {
        return view.legalActions()
                .map(l -> new LegalActionsResponse(true, l.canCheck(), l.callAmount(), l.canRaise(), l.minRaiseTo(),
                        l.maxRaiseTo()))
                .orElse(new LegalActionsResponse(false, false, 0, false, 0, 0));
    }

    /** Milliseconds left, measured now, so the client needn't trust its own clock. */
    private ActionClockResponse actionClock(TurnClock turnClock) {
        if (!turnClock.running()) {
            return new ActionClockResponse(-1, 0, 0);
        }
        Instant now = clock.instant();
        return new ActionClockResponse(turnClock.seat(), turnClock.actionLeft(now).toMillis(),
                turnClock.timeBankLeft(now).toMillis());
    }

    /** True if the viewer (in seat {@code viewerSeat}, or -1) may see this event. */
    public static boolean visibleTo(TableEvent event, int viewerSeat) {
        OptionalInt only = event.privateToSeat();
        return only.isEmpty() || only.getAsInt() == viewerSeat;
    }

    /** One event as a JSON-friendly map: {@code type} plus its fields, cards as codes. */
    public static Map<String, Object> event(TableEvent event) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", event.getClass().getSimpleName());
        switch (event) {
            case TableEvent.PlayerSatDown e -> {
                m.put("seat", e.seat());
                m.put("playerId", e.playerId());
                m.put("name", e.name());
                m.put("stack", e.stack());
            }
            case TableEvent.PlayerStoodUp e -> {
                m.put("seat", e.seat());
                m.put("stack", e.stack());
            }
            case TableEvent.PlayerSatOut e -> m.put("seat", e.seat());
            case TableEvent.PlayerSatIn e -> m.put("seat", e.seat());
            case TableEvent.HandStarted e -> {
                m.put("handNumber", e.handNumber());
                m.put("buttonSeat", e.buttonSeat());
                m.put("seats", e.seats());
            }
            case TableEvent.ForcedBetPosted e -> {
                m.put("seat", e.seat());
                m.put("bet", e.type().name());
                m.put("amount", e.amount());
                m.put("allIn", e.allIn());
            }
            case TableEvent.HoleCardsDealt e -> {
                m.put("seat", e.seat());
                m.put("cards", codes(e.cards()));
            }
            case TableEvent.ActionRequired e -> {
                LegalActions l = e.legal();
                m.put("seat", l.seat());
                m.put("callAmount", l.callAmount());
            }
            case TableEvent.ActionTaken e -> {
                m.put("seat", e.seat());
                m.put("action", e.type().name());
                m.put("added", e.added());
                m.put("streetBet", e.streetBet());
                m.put("stack", e.stackAfter());
            }
            case TableEvent.UncalledBetReturned e -> {
                m.put("seat", e.seat());
                m.put("amount", e.amount());
            }
            case TableEvent.StreetDealt e -> {
                m.put("street", e.street().name());
                m.put("cards", codes(e.cards()));
                m.put("board", codes(e.board()));
            }
            case TableEvent.HandShown e -> {
                m.put("seat", e.seat());
                m.put("cards", codes(e.cards()));
                m.put("rank", e.hand().rank().name());
                m.put("bestFive", codes(e.hand().bestFive()));
            }
            case TableEvent.HandMucked e -> m.put("seat", e.seat());
            case TableEvent.CardsShown e -> {
                m.put("handNumber", e.handNumber());
                m.put("seat", e.seat());
                m.put("cards", codes(e.cards()));
                m.put("rank", e.hand() == null ? null : e.hand().rank().name());
            }
            case TableEvent.PotAwarded e -> {
                m.put("potIndex", e.potIndex());
                m.put("amount", e.amount());
                m.put("eligibleSeats", e.eligibleSeats());
                Map<String, Long> winnings = new LinkedHashMap<>();
                e.winnings().forEach((seat, won) -> winnings.put(String.valueOf(seat), won));
                m.put("winnings", winnings);
            }
            case TableEvent.HandEnded e -> m.put("handNumber", e.handNumber());
        }
        return m;
    }

    private static List<String> codes(List<Card> cards) {
        return cards.stream().map(Card::code).toList();
    }
}
