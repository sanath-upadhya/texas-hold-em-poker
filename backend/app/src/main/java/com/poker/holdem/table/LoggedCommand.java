package com.poker.holdem.table;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.Command.Act;
import com.poker.holdem.engine.Command.ShowCards;
import com.poker.holdem.engine.Command.SitDown;
import com.poker.holdem.engine.Command.SitIn;
import com.poker.holdem.engine.Command.SitOut;
import com.poker.holdem.engine.Command.StandUp;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.Command.Timeout;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import tools.jackson.databind.json.JsonMapper;

/**
 * A command as stored in the hand log ({@code table_commands}), as JSON. The first entry of a
 * hand is its {@link StartHand} and carries the table as it was just before the hand, so the
 * hand can be rebuilt by restoring that snapshot and replaying the entries in order.
 */
public record LoggedCommand(
        String type,
        String playerId,
        String name,
        Integer seat,
        Long amount,
        ActionType action,
        String deck,
        TableEngine.Snapshot snapshot) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static LoggedCommand startHand(StartHand c, TableEngine.Snapshot before) {
        return new LoggedCommand("START_HAND", null, null, null, null, null, Card.toCodes(c.deck()), before);
    }

    public static LoggedCommand of(Command command) {
        return switch (command) {
            case SitDown c -> new LoggedCommand("SIT_DOWN", c.playerId(), c.name(), c.seat(), c.stack(), null, null, null);
            case StandUp c -> new LoggedCommand("STAND_UP", c.playerId(), null, null, null, null, null, null);
            case SitOut c -> new LoggedCommand("SIT_OUT", c.playerId(), null, null, null, null, null, null);
            case SitIn c -> new LoggedCommand("SIT_IN", c.playerId(), null, null, null, null, null, null);
            case Act c -> new LoggedCommand("ACT", c.playerId(), null, null, c.amount(), c.type(), null, null);
            case Timeout c -> new LoggedCommand("TIMEOUT", c.playerId(), null, null, null, null, null, null);
            case ShowCards c -> new LoggedCommand("SHOW_CARDS", c.playerId(), null, null, null, null, null, null);
            case StartHand c -> throw new IllegalArgumentException("Use startHand(...) with the snapshot");
        };
    }

    public Command toCommand() {
        return switch (type) {
            case "START_HAND" -> new StartHand(Card.fromCodes(deck));
            case "SIT_DOWN" -> new SitDown(playerId, name, seat, amount);
            case "STAND_UP" -> new StandUp(playerId);
            case "SIT_OUT" -> new SitOut(playerId);
            case "SIT_IN" -> new SitIn(playerId);
            case "ACT" -> new Act(playerId, action, amount);
            case "TIMEOUT" -> new Timeout(playerId);
            case "SHOW_CARDS" -> new ShowCards(playerId);
            default -> throw new IllegalArgumentException("Unknown logged command " + type);
        };
    }

    public boolean startsHand() {
        return "START_HAND".equals(type);
    }

    public String toJson() {
        return JSON.writeValueAsString(this);
    }

    public static LoggedCommand fromJson(String json) {
        return JSON.readValue(json, LoggedCommand.class);
    }
}
