package com.poker.holdem.table.api;

import com.poker.holdem.engine.IllegalActionException;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.persistence.entity.TableStatus;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.table.TableLeases;
import com.poker.holdem.table.TableService;
import com.poker.holdem.table.TableUnavailableException;
import com.poker.holdem.table.bus.BusReply;
import com.poker.holdem.table.bus.BusRequest;
import com.poker.holdem.table.bus.BusRequest.Op;
import com.poker.holdem.table.bus.TableBus;
import com.poker.holdem.table.practice.PracticeRoutes;
import com.poker.holdem.table.practice.PracticeTables;
import java.time.Duration;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * A player's way into any table, wherever it runs: on this server it goes straight to
 * {@link TableHost}, otherwise over the bus to the server holding the table's lease. If the table
 * moved meanwhile, it looks the owner up again and retries once. Practice tables are found through
 * {@link PracticeRoutes} instead; one whose server is gone has ended.
 */
@Component
public class TableGateway {

    private static final Logger log = LoggerFactory.getLogger(TableGateway.class);
    static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final TableService tables;
    private final TableLeases leases;
    private final TableHost host;
    private final TableBus bus;
    private final PokerTableRepository tableInfo;
    private final PracticeTables practice;
    private final PracticeRoutes practiceRoutes;
    private final java.time.Duration nodeTimeout;
    private final com.poker.holdem.table.TableAccess access;
    private final JsonMapper json = JsonMapper.builder().build();

    public TableGateway(TableService tables, TableLeases leases, TableHost host, TableBus bus,
                        PokerTableRepository tableInfo, PracticeTables practice, PracticeRoutes practiceRoutes,
                        com.poker.holdem.table.ClusterProperties cluster) {
        this(tables, leases, host, bus, tableInfo, practice, practiceRoutes, cluster,
                com.poker.holdem.table.TableAccess.ANYONE);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public TableGateway(TableService tables, TableLeases leases, TableHost host, TableBus bus,
                        PokerTableRepository tableInfo, PracticeTables practice, PracticeRoutes practiceRoutes,
                        com.poker.holdem.table.ClusterProperties cluster, com.poker.holdem.table.TableAccess access) {
        this.access = access;
        this.practice = practice;
        this.practiceRoutes = practiceRoutes;
        this.nodeTimeout = cluster.leaseTtl();
        this.tables = tables;
        this.leases = leases;
        this.host = host;
        this.bus = bus;
        this.tableInfo = tableInfo;
    }

    public TableStateResponse state(long tableId, UUID user) {
        return call(tableId, Op.STATE, user, null, null, null);
    }

    public TableStateResponse sitDown(long tableId, UUID user, int seat, long buyIn) {
        return call(tableId, Op.SIT_DOWN, user, seat, buyIn, null);
    }

    public TableStateResponse standUp(long tableId, UUID user) {
        return call(tableId, Op.STAND_UP, user, null, null, null);
    }

    public TableStateResponse sitOut(long tableId, UUID user) {
        return call(tableId, Op.SIT_OUT, user, null, null, null);
    }

    public TableStateResponse sitIn(long tableId, UUID user) {
        return call(tableId, Op.SIT_IN, user, null, null, null);
    }

    public TableStateResponse act(long tableId, UUID user, ActionType type, long amount) {
        return call(tableId, Op.ACT, user, null, amount, type.name());
    }

    public TableStateResponse showCards(long tableId, UUID user) {
        return call(tableId, Op.SHOW_CARDS, user, null, null, null);
    }

    /** At a practice table, between hands: refills the player's stack for free. */
    public TableStateResponse practiceRebuy(long tableId, UUID user) {
        return call(tableId, Op.PRACTICE_REBUY, user, null, null, null);
    }

    /** At a practice table: turns the player's coach on or off. */
    public TableStateResponse practiceCoach(long tableId, UUID user, boolean on) {
        return call(tableId, Op.PRACTICE_COACH, user, null, on ? 1L : 0L, null);
    }

    /** Ends the player's practice table, wherever it runs. */
    public void endPractice(long tableId, UUID user) {
        BusRequest request = new BusRequest(UUID.randomUUID().toString(), leases.nodeId(), tableId,
                Op.PRACTICE_END, user.toString(), null, null, null);
        BusReply reply = practiceReply(request);
        if (reply.error() != null && reply.error() != BusReply.Error.MOVED) {
            throw new NoSuchElementException(reply.message());
        }
        // Gone from its server already (or it never answered): forgetting the route is enough.
        practiceRoutes.delete(tableId);
    }

    private TableStateResponse call(long tableId, Op op, UUID user, Integer seat, Long amount, String action) {
        BusRequest request = new BusRequest(UUID.randomUUID().toString(), leases.nodeId(), tableId, op,
                user.toString(), seat, amount, action);
        if (PracticeRoutes.isPractice(tableId)) {
            BusReply reply = practiceReply(request);
            if (reply.error() == BusReply.Error.MOVED) {
                practiceRoutes.delete(tableId);
                throw new NoSuchElementException("This practice table has ended");
            }
            return result(reply);
        }
        // A private table is open to its members only; to anyone else it doesn't exist.
        if (!access.allows(tableId, user)) {
            throw new NoSuchElementException("No table " + tableId);
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            BusReply reply = tables.runs(tableId) ? host.handle(request) : remote(request);
            if (reply.error() == null) {
                return json.readValue(reply.state(), TableStateResponse.class);
            }
            switch (reply.error()) {
                case ILLEGAL -> throw new IllegalActionException(reply.message());
                case NOT_FOUND -> throw new NoSuchElementException(reply.message());
                case INVALID -> throw new IllegalArgumentException(reply.message());
                case MOVED -> log.debug("Table moved, asking again: table={} op={}", tableId, op);
            }
        }
        throw new TableUnavailableException("Table " + tableId + " is moving to another server; try again in a few seconds");
    }

    private TableStateResponse result(BusReply reply) {
        if (reply.error() == null) {
            return json.readValue(reply.state(), TableStateResponse.class);
        }
        switch (reply.error()) {
            case ILLEGAL -> throw new IllegalActionException(reply.message());
            case INVALID -> throw new IllegalArgumentException(reply.message());
            default -> throw new NoSuchElementException(reply.message());
        }
    }

    /**
     * Sends a practice request to the table's server. MOVED if that server no longer runs it or
     * has stopped; a server that is alive but slow gives {@link TableUnavailableException}.
     */
    private BusReply practiceReply(BusRequest request) {
        long tableId = request.tableId();
        if (practice.runs(tableId)) {
            return host.handle(request);
        }
        String owner = practiceRoutes.ownerOf(tableId)
                .orElseThrow(() -> new NoSuchElementException("This practice table has ended"));
        if (owner.equals(leases.nodeId())) {
            return BusReply.failed(request.id(), BusReply.Error.MOVED, "Not running here any more");
        }
        try {
            return bus.send(owner, request, TIMEOUT).join();
        } catch (CompletionException e) {
            if (practiceRoutes.alive(owner, nodeTimeout)) {
                log.warn("Practice table server did not answer: table={} owner={} op={}", tableId, owner,
                        request.op());
                throw new TableUnavailableException("The practice table's server is busy; try again in a few seconds");
            }
            return BusReply.failed(request.id(), BusReply.Error.MOVED, "Its server has stopped");
        }
    }

    private BusReply remote(BusRequest request) {
        long tableId = request.tableId();
        Optional<String> owner = leases.ownerOf(tableId);
        if (owner.isEmpty()) {
            boolean open = tableInfo.findById(tableId).map(t -> t.getStatus() == TableStatus.OPEN).orElse(false);
            if (!open) {
                throw new NoSuchElementException("No table " + tableId);
            }
            throw new TableUnavailableException("Table " + tableId + " is starting; try again in a few seconds");
        }
        try {
            return bus.send(owner.get(), request, TIMEOUT).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof TimeoutException) {
                log.warn("Table server did not answer: table={} owner={} op={}", tableId, owner.get(), request.op());
            } else {
                log.warn("Table request failed: table={} owner={} op={} error={}", tableId, owner.get(), request.op(),
                        String.valueOf(e.getCause()));
            }
            return BusReply.failed(request.id(), BusReply.Error.MOVED, "No answer");
        }
    }
}
