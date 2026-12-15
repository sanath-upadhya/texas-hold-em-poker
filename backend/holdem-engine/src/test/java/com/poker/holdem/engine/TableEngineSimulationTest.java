package com.poker.holdem.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.poker.holdem.engine.Command.Act;
import com.poker.holdem.engine.Command.SitDown;
import com.poker.holdem.engine.Command.StandUp;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.TableEvent.HandEnded;
import com.poker.holdem.engine.TableEvent.HoleCardsDealt;
import com.poker.holdem.engine.TableEvent.PotAwarded;
import com.poker.holdem.engine.TableEvent.StreetDealt;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Plays many hands between random bots at tables of every size and checks the things that must
 * always hold: the engine accepts every action it offered as legal, every hand ends, no card is
 * dealt twice, and no chip is created or lost (the engine also checks that after every command).
 */
class TableEngineSimulationTest {

    private static final int HANDS = 100_000;

    @Test
    void randomBotsPlayManyHandsWithoutBreakingTheRules() {
        Random random = new Random(42);
        int handsPlayed = 0;
        int showdowns = 0;
        int sidePots = 0;
        while (handsPlayed < HANDS) {
            int players = 2 + random.nextInt(8);
            TableConfig config = new TableConfig(5, 10, random.nextInt(4) == 0 ? 2 : 0, 10);
            TableEngine engine = new TableEngine(config);
            long total = 0;
            for (int p = 0; p < players; p++) {
                long stack = 20 + random.nextInt(2000);
                engine.apply(new SitDown("bot" + p, "Bot " + p, p, stack));
                total += stack;
            }
            // Play this table until fewer than two players have chips, or 200 hands.
            for (int h = 0; h < 200 && engine.playersReadyForHand() >= 2; h++) {
                Deck deck = new Deck();
                deck.shuffle(random);
                List<Card> cards = new ArrayList<>();
                while (deck.remaining() > 0) {
                    cards.add(deck.deal());
                }
                List<TableEvent> events = new ArrayList<>(engine.apply(new StartHand(cards)));
                int commands = 0;
                while (engine.isHandRunning()) {
                    if (++commands > 500) {
                        fail("Hand did not end");
                    }
                    String player = engine.playerToAct().orElseThrow(
                            () -> new AssertionError("Hand running but nobody to act"));
                    LegalActions legal = engine.legalActions(player).orElseThrow();
                    events.addAll(engine.apply(randomAction(player, legal, random)));
                }
                assertTrue(events.getLast() instanceof HandEnded, "last event ends the hand");
                assertEquals(total, engine.chipsOnTable());
                assertNoCardTwice(events);
                long pots = events.stream().filter(PotAwarded.class::isInstance).count();
                if (events.stream().anyMatch(TableEvent.HandShown.class::isInstance)) {
                    showdowns++;
                }
                if (pots > 1) {
                    sidePots++;
                }
                handsPlayed++;
            }
            for (int p = 0; p < players; p++) {
                engine.apply(new StandUp("bot" + p));
            }
            assertEquals(0, engine.chipsOnTable(), "everything that sat down stood up again");
            assertFalse(engine.isHandRunning());
        }
        assertTrue(showdowns > HANDS / 10, "simulation reached showdown often: " + showdowns);
        assertTrue(sidePots > 100, "simulation built side pots: " + sidePots);
    }

    private static Command randomAction(String player, LegalActions legal, Random random) {
        int roll = random.nextInt(100);
        if (roll < 15) {
            return new Act(player, ActionType.FOLD, 0);
        }
        if (roll < 70 || !legal.canRaise()) {
            return new Act(player, legal.canCheck() ? ActionType.CHECK : ActionType.CALL, 0);
        }
        if (roll < 80) {
            return new Act(player, ActionType.ALL_IN, 0);
        }
        long span = legal.maxRaiseTo() - legal.minRaiseTo();
        long to = legal.minRaiseTo() + (span == 0 ? 0 : (long) (random.nextDouble() * span));
        return new Act(player, random.nextBoolean() ? ActionType.BET : ActionType.RAISE, to);
    }

    private static void assertNoCardTwice(List<TableEvent> events) {
        Set<Card> seen = new HashSet<>();
        for (TableEvent e : events) {
            List<Card> cards = switch (e) {
                case HoleCardsDealt d -> d.cards();
                case StreetDealt s -> s.cards();
                default -> List.of();
            };
            for (Card c : cards) {
                assertTrue(seen.add(c), "card dealt twice: " + c);
            }
        }
    }
}
