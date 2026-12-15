package com.poker.holdem.table.bots;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableEngine.SeatSnapshot;
import com.poker.holdem.engine.TableEngine.Snapshot;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.table.BotPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Bot-vs-bot matches on the real engine, scored in big blinds won per 100 hands. Every deal is
 * played once per seating rotation ("duplicate" poker), so each bot gets every seat's cards and
 * position and luck largely cancels out: what's left is how well each one plays. Used by the
 * nightly tuning ({@code tuning.BotTuner}) and the bot strength tests.
 */
public final class BotMatch {

    public static final long BIG_BLIND = 10;
    public static final long STACK = 100 * BIG_BLIND;

    /** Big blinds per 100 hands for each player, in the order given. */
    public record Result(double[] bbPer100, int hands) {}

    private BotMatch() {}

    /**
     * Plays {@code deals} deals, each once per seating rotation, so {@code deals} times the
     * number of players hands in all. The same seed deals the same cards.
     */
    public static Result play(List<BotPolicy> players, int deals, long seed) {
        int n = players.size();
        TableConfig config = new TableConfig(BIG_BLIND / 2, BIG_BLIND, 0, n);
        Random cards = new Random(seed);
        Random decisions = new Random(seed * 31 + 7);
        long[] won = new long[n];
        int handNumber = 0;
        int hands = 0;
        for (int d = 0; d < deals; d++) {
            Deck deck = new Deck();
            deck.shuffle(cards);
            List<Card> order = new ArrayList<>();
            while (deck.remaining() > 0) {
                order.add(deck.deal());
            }
            for (int rotation = 0; rotation < n; rotation++) {
                // Seat s holds player (s + rotation) % n; the button lands on seat 0.
                List<SeatSnapshot> seats = new ArrayList<>();
                for (int s = 0; s < n; s++) {
                    int p = (s + rotation) % n;
                    seats.add(new SeatSnapshot(s, "p" + p, "P" + p, STACK, false));
                }
                TableEngine engine = TableEngine.restore(config, new Snapshot(n - 1, handNumber, seats));
                engine.apply(new Command.StartHand(order));
                handNumber++;
                int actions = 0;
                while (engine.isHandRunning()) {
                    if (++actions > 500) {
                        throw new AssertionError("Hand did not end");
                    }
                    String id = engine.playerToAct().orElseThrow();
                    int p = Integer.parseInt(id.substring(1));
                    LegalActions legal = engine.legalActions(id).orElseThrow();
                    BotPolicy.Move move = players.get(p).decide(engine.view(id), legal, decisions);
                    engine.apply(new Command.Act(id, move.type(), move.amount()));
                }
                for (SeatSnapshot s : engine.snapshot().seats()) {
                    won[Integer.parseInt(s.playerId().substring(1))] += s.stack() - STACK;
                }
                hands++;
            }
        }
        double[] bbPer100 = new double[n];
        for (int p = 0; p < n; p++) {
            bbPer100[p] = won[p] * 100.0 / BIG_BLIND / hands;
        }
        return new Result(bbPer100, hands);
    }
}
