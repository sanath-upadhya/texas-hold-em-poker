package com.poker.holdem.table;

import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.logging.GameEventLog;
import com.poker.holdem.model.Card;
import com.poker.holdem.persistence.entity.HandActionEntity;
import com.poker.holdem.persistence.entity.HandEntity;
import com.poker.holdem.persistence.entity.HandPlayerEntity;
import com.poker.holdem.persistence.entity.PokerTableEntity;
import com.poker.holdem.persistence.entity.PotEntity;
import com.poker.holdem.persistence.entity.PotWinnerEntity;
import com.poker.holdem.persistence.entity.SeatStatus;
import com.poker.holdem.persistence.repository.HandRepository;
import com.poker.holdem.persistence.repository.PokerTableRepository;
import com.poker.holdem.persistence.repository.TableSeatRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Saves live tables' hands to Postgres. Player ids are user ids (UUIDs). Every write is fenced by
 * the table's lease, so a server that lost the table can't change it.
 */
@Component
public class JpaTablePersistence implements TablePersistence {

    private final CommandLog commandLog;
    private final HandRepository hands;
    private final PokerTableRepository tables;
    private final TableSeatRepository seats;
    private final UserRepository users;
    private final TransactionTemplate tx;
    private final GameEventLog gameLog;
    private final TableLeases leases;

    public JpaTablePersistence(CommandLog commandLog, HandRepository hands, PokerTableRepository tables,
                               TableSeatRepository seats, UserRepository users, TransactionTemplate tx,
                               GameEventLog gameLog, TableLeases leases) {
        this.leases = leases;
        this.commandLog = commandLog;
        this.hands = hands;
        this.tables = tables;
        this.seats = seats;
        this.users = users;
        this.tx = tx;
        this.gameLog = gameLog;
    }

    @Override
    public void commandApplied(long tableId, int handNumber, int sequence, LoggedCommand command) {
        tx.executeWithoutResult(status -> {
            leases.fence(tableId);
            commandLog.append(tableId, handNumber, sequence, command);
        });
        if (command.startsHand()) {
            List<String> players = command.snapshot().seats().stream()
                    .filter(s -> !s.sittingOut() && s.stack() > 0)
                    .map(TableEngine.SeatSnapshot::name)
                    .toList();
            gameLog.handStarted(tableId, handNumber, players);
        }
    }

    @Override
    public void handFinished(HandRecord record) {
        tx.executeWithoutResult(status -> {
            leases.fence(record.tableId());
            PokerTableEntity table = tables.getReferenceById(record.tableId());
            HandEntity hand = new HandEntity(table, record.handNumber(), record.buttonSeat(), record.startedAt());
            hand.setBoard(Card.toCodes(record.board()));
            hand.setEndedAt(record.endedAt());
            Map<Integer, UUID> userBySeat = new HashMap<>();
            for (HandRecord.PlayerRecord p : record.players()) {
                UUID userId = UUID.fromString(p.playerId());
                userBySeat.put(p.seat(), userId);
                hand.addPlayer(new HandPlayerEntity(users.getReferenceById(userId), p.seat(), p.startingStack(),
                        p.holeCards().isEmpty() ? null : Card.toCodes(p.holeCards()),
                        p.outcome(), p.handRank(), p.cardsShown(), p.netResult()));
            }
            int sequence = 1;
            for (HandRecord.ActionRecord a : record.actions()) {
                hand.addAction(new HandActionEntity(sequence++, users.getReferenceById(UUID.fromString(a.playerId())),
                        a.street(), a.type(), a.amount(), a.streetTotal()));
            }
            for (HandRecord.PotRecord p : record.pots()) {
                PotEntity pot = hand.addPot(new PotEntity(p.index(), p.amount()));
                p.winnings().forEach((seat, won) ->
                        pot.addWinner(new PotWinnerEntity(users.getReferenceById(userBySeat.get(seat)), won)));
            }
            hands.save(hand);

            for (TableEngine.SeatSnapshot s : record.seatsAfter()) {
                seats.findByTableIdAndUserId(record.tableId(), UUID.fromString(s.playerId())).ifPresent(seat -> {
                    seat.setStack(s.stack());
                    seat.setStatus(s.sittingOut() ? SeatStatus.SITTING_OUT : SeatStatus.ACTIVE);
                });
            }
            commandLog.clear(record.tableId());
        });

        Map<Integer, String> names = new HashMap<>();
        record.players().forEach(p -> names.put(p.seat(), p.name()));
        List<String> winners = new ArrayList<>();
        for (HandRecord.PotRecord pot : record.pots()) {
            pot.winnings().forEach((seat, won) -> winners.add(names.get(seat) + " +" + won));
        }
        gameLog.handFinished(record.tableId(), record.handNumber(), record.totalPot(),
                Card.toCodes(record.board()), winners);
    }

    @Override
    public void cardsShown(long tableId, int handNumber, int seat) {
        tx.executeWithoutResult(status -> {
            leases.fence(tableId);
            hands.markCardsShown(tableId, handNumber, seat);
        });
    }
}
