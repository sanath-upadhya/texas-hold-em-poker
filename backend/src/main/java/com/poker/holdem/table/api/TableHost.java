package com.poker.holdem.table.api;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.table.LeaseLostException;
import com.poker.holdem.table.TableActor;
import com.poker.holdem.table.TableService;
import com.poker.holdem.table.TurnClock;
import com.poker.holdem.table.bus.BusReply;
import com.poker.holdem.table.bus.BusRequest;
import com.poker.holdem.table.bus.TableBus;
import com.poker.holdem.table.practice.PracticeRoutes;
import com.poker.holdem.table.practice.PracticeTables;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The table-running side of the bus: answers requests for the tables this server runs, and
 * publishes every change of them.
 *
 * <p>A change goes out once, already cut into what each seated player may see (their own hole
 * cards) plus the spectators' view: {@code {"public": {"state", "events"}, "players": {"<id>":
 * {"state", "events"}}}}. Servers pick each connected player's part.
 */
@Component
public class TableHost {

    private static final Logger log = LoggerFactory.getLogger(TableHost.class);

    private final TableService tables;
    private final TableResponses responses;
    private final TableBus bus;
    private final PracticeTables practice;
    private final JsonMapper json = JsonMapper.builder().build();
    /** Each table's latest change here, for answering a request that raced a handoff. */
    private final Map<Long, TableActor.Update> lastUpdates = new java.util.concurrent.ConcurrentHashMap<>();

    public TableHost(TableService tables, TableResponses responses, TableBus bus, PracticeTables practice) {
        this.tables = tables;
        this.responses = responses;
        this.bus = bus;
        this.practice = practice;
        bus.onRequest(this::handle);
        tables.onStarted(id -> broadcastChanges(id, listener -> tables.subscribe(id, listener)));
        practice.onStarted(id -> broadcastChanges(id, listener -> practice.subscribe(id, listener)));
    }

    /** Applies a request to a table running here, answering with the player's view. */
    public BusReply handle(BusRequest request) {
        long tableId = request.tableId();
        if (PracticeRoutes.isPractice(tableId)) {
            return handlePractice(request);
        }
        if (!tables.runs(tableId)) {
            return BusReply.failed(request.id(), BusReply.Error.MOVED, "Table " + tableId + " is not run here");
        }
        try {
            UUID user = UUID.fromString(request.userId());
            switch (request.op()) {
                case STATE -> { }
                case SIT_DOWN -> tables.sitDown(tableId, user, request.seat(), request.amount());
                case STAND_UP -> tables.standUp(tableId, user);
                case SIT_OUT -> tables.sitOut(tableId, user);
                case SIT_IN -> tables.sitIn(tableId, user);
                case SHOW_CARDS -> tables.showCards(tableId, user);
                case ACT -> tables.act(tableId, user, ActionType.valueOf(request.action()),
                        request.amount() == null ? 0 : request.amount());
                case PRACTICE_REBUY, PRACTICE_END, PRACTICE_COACH ->
                        throw new IllegalActionException("Table " + tableId + " is not a practice table");
            }
            return BusReply.ok(request.id(), json.writeValueAsString(stateAfter(tableId, user)));
        } catch (IllegalActionException e) {
            return BusReply.failed(request.id(), BusReply.Error.ILLEGAL, e.getMessage());
        } catch (LeaseLostException | NoSuchElementException e) {
            return BusReply.failed(request.id(), BusReply.Error.MOVED, e.getMessage());
        } catch (IllegalArgumentException | NullPointerException e) {
            return BusReply.failed(request.id(), BusReply.Error.INVALID, "Bad request: " + e.getMessage());
        }
    }

    /**
     * A request for a practice table: only its player may use it. Replies MOVED if it doesn't
     * run here (its server restarted), NOT_FOUND if it isn't the player's.
     */
    private BusReply handlePractice(BusRequest request) {
        long tableId = request.tableId();
        if (!practice.runs(tableId)) {
            return BusReply.failed(request.id(), BusReply.Error.MOVED, "Practice table " + tableId + " is not run here");
        }
        try {
            UUID user = UUID.fromString(request.userId());
            practice.settingsFor(tableId, user);
            switch (request.op()) {
                case STATE -> { }
                case SIT_DOWN -> throw new IllegalActionException("Your seat at a practice table is kept for you");
                case STAND_UP -> throw new IllegalActionException("End the practice table to leave it");
                case SIT_OUT -> practice.sitOut(tableId, user);
                case SIT_IN -> practice.sitIn(tableId, user);
                case SHOW_CARDS -> practice.showCards(tableId, user);
                case ACT -> practice.act(tableId, user, ActionType.valueOf(request.action()),
                        request.amount() == null ? 0 : request.amount());
                case PRACTICE_REBUY -> practice.rebuy(tableId, user);
                case PRACTICE_COACH -> practice.setCoach(tableId, user, request.amount() != null && request.amount() == 1);
                case PRACTICE_END -> {
                    practice.end(tableId);
                    return BusReply.ok(request.id(), "null");
                }
            }
            return BusReply.ok(request.id(), json.writeValueAsString(responses.state(tableId,
                    practice.view(tableId, user), user.toString(), practice.turnClock(tableId))));
        } catch (IllegalActionException e) {
            return BusReply.failed(request.id(), BusReply.Error.ILLEGAL, e.getMessage());
        } catch (NoSuchElementException e) {
            return BusReply.failed(request.id(), BusReply.Error.NOT_FOUND, e.getMessage());
        } catch (IllegalArgumentException | NullPointerException e) {
            return BusReply.failed(request.id(), BusReply.Error.INVALID, "Bad request: " + e.getMessage());
        }
    }

    /**
     * The player's view right after their request. If the table was handed off in between (the
     * request ended the last hand before a handoff), the view from its last change here.
     */
    private TableStateResponse stateAfter(long tableId, UUID user) {
        try {
            return responses.state(tableId, tables.view(tableId, user), user.toString(), tables.turnClock(tableId));
        } catch (NoSuchElementException e) {
            TableActor.Update last = lastUpdates.get(tableId);
            if (last == null) {
                throw e;
            }
            return responses.state(tableId, last.viewFor(user.toString()), user.toString(), TurnClock.NONE);
        }
    }

    private void broadcastChanges(long tableId, Consumer<Consumer<TableActor.Update>> subscribe) {
        lastUpdates.remove(tableId);
        subscribe.accept(update -> {
            if (!PracticeRoutes.isPractice(tableId)) {
                lastUpdates.put(tableId, update); // practice tables have no handoffs
            }
            try {
                bus.publish(tableId, payload(update));
            } catch (RuntimeException e) {
                log.warn("Table update not published: table={} error={}", tableId, e.toString());
            }
        });
    }

    /** Runs on the table's thread, right after the change. */
    private String payload(TableActor.Update update) {
        ObjectNode root = json.createObjectNode();
        root.put("tableId", update.tableId());
        root.set("public", part(update, null, -1));
        ObjectNode players = root.putObject("players");
        for (Map.Entry<String, com.poker.holdem.engine.TableView> e : update.playerViews().entrySet()) {
            int seat = e.getValue().seats().stream().filter(s -> s.playerId().equals(e.getKey()))
                    .mapToInt(s -> s.seat()).findFirst().orElse(-1);
            players.set(e.getKey(), part(update, e.getKey(), seat));
        }
        return root.toString();
    }

    private ObjectNode part(TableActor.Update update, String viewerId, int seat) {
        ObjectNode part = json.createObjectNode();
        part.set("state", json.valueToTree(
                responses.state(update.tableId(), update.viewFor(viewerId), viewerId, update.clock())));
        List<Map<String, Object>> events = update.events().stream()
                .filter(ev -> TableResponses.visibleTo(ev, seat))
                .map(TableResponses::event)
                .toList();
        part.set("events", json.valueToTree(events));
        return part;
    }
}
