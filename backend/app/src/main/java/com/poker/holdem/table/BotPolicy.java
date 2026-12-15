package com.poker.holdem.table;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import java.util.Random;

/**
 * Decides a bot's move from what the bot can see. Bots get the same view and legal actions as a
 * person and their move goes through the same rules, so a bot can't cheat or break the table.
 */
public interface BotPolicy {

    /** A move: {@code amount} is the "raise to" total for BET and RAISE, otherwise 0. */
    record Move(ActionType type, long amount) {}

    Move decide(TableView view, LegalActions legal, Random random);
}
