package com.poker.holdem.engine;

import com.poker.holdem.engine.TableEvent.ActionRequired;
import com.poker.holdem.engine.TableEvent.ActionTaken;
import com.poker.holdem.engine.TableEvent.CardsShown;
import com.poker.holdem.engine.TableEvent.ForcedBetPosted;
import com.poker.holdem.engine.TableEvent.HandEnded;
import com.poker.holdem.engine.TableEvent.HandMucked;
import com.poker.holdem.engine.TableEvent.HandShown;
import com.poker.holdem.engine.TableEvent.HandStarted;
import com.poker.holdem.engine.TableEvent.HoleCardsDealt;
import com.poker.holdem.engine.TableEvent.PlayerSatDown;
import com.poker.holdem.engine.TableEvent.PlayerSatIn;
import com.poker.holdem.engine.TableEvent.PlayerSatOut;
import com.poker.holdem.engine.TableEvent.PlayerStoodUp;
import com.poker.holdem.engine.TableEvent.PotAwarded;
import com.poker.holdem.engine.TableEvent.StreetDealt;
import com.poker.holdem.engine.TableEvent.UncalledBetReturned;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.EvaluatedHand;
import com.poker.holdem.model.Rank;
import com.poker.holdem.model.Suit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds the parity fixtures for the Python copy of the rules in {@code training/holdem}: hands
 * played on the real {@link TableEngine} (every command with the events it produced, or that it
 * was refused) and hands scored by the real {@link HandEvaluator}. The Python tests replay them
 * and must get exactly the same events. {@link ParityFixturesTest} checks the committed files are
 * what the engine produces today.
 */
final class ParityFixtures {

    static final String ENGINE_FILE = "engine.jsonl";
    static final String EVALUATOR_FILE = "evaluator.jsonl";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final long SEED = 20261206L;
    private static final int TABLES = 120;
    private static final int RANDOM_HANDS = 4000;

    private ParityFixtures() {}

    /** One JSON line per table: its config and every step. */
    static String engine() {
        Random random = new Random(SEED);
        StringBuilder out = new StringBuilder();
        for (int t = 0; t < TABLES; t++) {
            out.append(JSON.writeValueAsString(table(random, t))).append('\n');
        }
        return out.toString();
    }

    /** One JSON line per scored hand. */
    static String evaluator() {
        Random random = new Random(SEED + 1);
        StringBuilder out = new StringBuilder();
        List<List<Card>> hands = new ArrayList<>();
        for (int i = 0; i < RANDOM_HANDS; i++) {
            hands.add(deal(random, 5 + random.nextInt(3), List.of()));
        }
        for (int i = 0; i < 150; i++) {
            hands.add(deal(random, 7, straightFlush(random)));
            hands.add(deal(random, 7, quads(random)));
            hands.add(deal(random, 7, twoTrips(random)));
            hands.add(deal(random, 7, wheel(random)));
            hands.add(deal(random, 6 + random.nextInt(2), flushCards(random)));
        }
        for (List<Card> cards : hands) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("cards", codes(cards));
            line.put("hand", hand(HandEvaluator.evaluate(cards)));
            out.append(JSON.writeValueAsString(line)).append('\n');
        }
        return out.toString();
    }

    // -------------------------------------------------------------------------------------------
    // Tables
    // -------------------------------------------------------------------------------------------

    private static Map<String, Object> table(Random random, int index) {
        int maxSeats = 2 + random.nextInt(8);
        long smallBlind = 1 + random.nextInt(10);
        long bigBlind = smallBlind * (random.nextBoolean() ? 2 : 1 + random.nextInt(3));
        long ante = random.nextInt(4) == 0 ? 1 + random.nextInt((int) smallBlind + 1) : 0;
        TableConfig config = new TableConfig(smallBlind, bigBlind, ante, maxSeats);
        TableEngine engine = new TableEngine(config);
        List<Map<String, Object>> steps = new ArrayList<>();
        int nextPlayer = 0;

        int players = 2 + random.nextInt(maxSeats - 1);
        List<Integer> free = new ArrayList<>();
        for (int s = 0; s < maxSeats; s++) {
            free.add(s);
        }
        Collections.shuffle(free, random);
        for (int i = 0; i < players; i++) {
            nextPlayer++;
            step(engine, steps, new Command.SitDown("p" + nextPlayer, "Player " + nextPlayer, free.get(i),
                    stack(random, bigBlind)));
        }

        int hands = 3 + random.nextInt(6);
        for (int h = 0; h < hands; h++) {
            between(engine, steps, random, config);
            if (engine.playersReadyForHand() < 2) {
                break;
            }
            List<Card> deck = shuffled(random);
            step(engine, steps, new Command.StartHand(deck));
            int guard = 0;
            while (engine.isHandRunning() && guard++ < 200) {
                String player = engine.playerToAct().orElseThrow();
                if (random.nextInt(25) == 0) {
                    step(engine, steps, illegal(engine, random, player));
                }
                step(engine, steps, move(engine, random, player));
            }
            // Sometimes a player with hidden cards shows them, or someone tries to without any.
            for (TableView.SeatView s : engine.view(null).seats()) {
                if (random.nextInt(6) == 0) {
                    step(engine, steps, new Command.ShowCards(s.playerId()));
                }
            }
            // Busted players leave, and now and then someone new sits down.
            for (TableView.SeatView s : engine.view(null).seats()) {
                if (s.stack() == 0) {
                    step(engine, steps, new Command.StandUp(s.playerId()));
                }
            }
            if (random.nextInt(3) == 0) {
                for (int s = 0; s < maxSeats; s++) {
                    int seat = s;
                    if (engine.view(null).seats().stream().noneMatch(v -> v.seat() == seat)) {
                        nextPlayer++;
                        step(engine, steps, new Command.SitDown("p" + nextPlayer, "Player " + nextPlayer, seat,
                                stack(random, bigBlind)));
                        break;
                    }
                }
            }
        }
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("table", index);
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("smallBlind", smallBlind);
        cfg.put("bigBlind", bigBlind);
        cfg.put("ante", ante);
        cfg.put("maxSeats", maxSeats);
        line.put("config", cfg);
        line.put("steps", steps);
        return line;
    }

    /** Between hands: an occasional sit out, sit in, or a seat that is already taken. */
    private static void between(TableEngine engine, List<Map<String, Object>> steps, Random random,
                                TableConfig config) {
        List<TableView.SeatView> seated = engine.view(null).seats();
        if (seated.isEmpty()) {
            return;
        }
        TableView.SeatView someone = seated.get(random.nextInt(seated.size()));
        switch (random.nextInt(8)) {
            case 0 -> step(engine, steps, new Command.SitOut(someone.playerId()));
            case 1 -> step(engine, steps, new Command.SitIn(someone.playerId()));
            case 2 -> step(engine, steps, new Command.SitDown("x", "Taken", someone.seat(), config.bigBlind()));
            default -> {
                // Anyone sitting out comes back most of the time, so hands keep going.
                for (TableView.SeatView s : seated) {
                    if (s.sittingOut() && random.nextBoolean()) {
                        step(engine, steps, new Command.SitIn(s.playerId()));
                    }
                }
            }
        }
    }

    private static Command move(TableEngine engine, Random random, String player) {
        LegalActions legal = engine.legalActions(player).orElseThrow();
        int roll = random.nextInt(100);
        if (roll < 3) {
            return new Command.Timeout(player);
        }
        if (legal.canRaise() && roll < 30) {
            if (roll < 8) {
                return new Command.Act(player, ActionType.ALL_IN, 0);
            }
            long span = legal.maxRaiseTo() - legal.minRaiseTo();
            long to = legal.minRaiseTo() + (span == 0 ? 0 : (long) (random.nextDouble() * random.nextDouble() * span));
            return new Command.Act(player, random.nextBoolean() ? ActionType.RAISE : ActionType.BET, to);
        }
        if (legal.canCheck()) {
            return new Command.Act(player, roll < 33 ? ActionType.FOLD : ActionType.CHECK, 0);
        }
        if (roll < 45) {
            return new Command.Act(player, ActionType.FOLD, 0);
        }
        return new Command.Act(player, roll < 50 ? ActionType.ALL_IN : ActionType.CALL, 0);
    }

    /** A command the engine should refuse, to check the copy refuses it too. */
    private static Command illegal(TableEngine engine, Random random, String player) {
        LegalActions legal = engine.legalActions(player).orElseThrow();
        String other = engine.view(null).seats().stream()
                .map(TableView.SeatView::playerId).filter(p -> !p.equals(player)).findFirst().orElse("nobody");
        return switch (random.nextInt(6)) {
            case 0 -> new Command.Act(other, ActionType.CALL, 0);
            case 1 -> new Command.Act(player, legal.canCheck() ? ActionType.CALL : ActionType.CHECK, 0);
            case 2 -> new Command.Act(player, ActionType.RAISE, Math.max(0, legal.minRaiseTo() - 1));
            case 3 -> new Command.Act(player, ActionType.RAISE, legal.maxRaiseTo() + 1);
            case 4 -> new Command.StandUp(player);
            default -> new Command.ShowCards(player);
        };
    }

    private static long stack(Random random, long bigBlind) {
        return switch (random.nextInt(5)) {
            case 0 -> 1 + random.nextInt((int) bigBlind * 3); // short: blinds and side pots
            case 1 -> bigBlind * (10 + random.nextInt(30));
            default -> bigBlind * (50 + random.nextInt(200));
        };
    }

    private static void step(TableEngine engine, List<Map<String, Object>> steps, Command command) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("command", command(command));
        try {
            List<Object> events = new ArrayList<>();
            for (TableEvent e : engine.apply(command)) {
                events.add(event(e));
            }
            step.put("events", events);
        } catch (IllegalActionException e) {
            step.put("refused", true);
        }
        steps.add(step);
    }

    // -------------------------------------------------------------------------------------------
    // JSON shapes (the Python side reads exactly these)
    // -------------------------------------------------------------------------------------------

    private static Map<String, Object> command(Command command) {
        Map<String, Object> m = new LinkedHashMap<>();
        switch (command) {
            case Command.SitDown c -> {
                m.put("type", "SitDown");
                m.put("playerId", c.playerId());
                m.put("name", c.name());
                m.put("seat", c.seat());
                m.put("stack", c.stack());
            }
            case Command.StandUp c -> put(m, "StandUp", c.playerId());
            case Command.SitOut c -> put(m, "SitOut", c.playerId());
            case Command.SitIn c -> put(m, "SitIn", c.playerId());
            case Command.Timeout c -> put(m, "Timeout", c.playerId());
            case Command.ShowCards c -> put(m, "ShowCards", c.playerId());
            case Command.StartHand c -> {
                m.put("type", "StartHand");
                m.put("deck", codes(c.deck()));
            }
            case Command.Act c -> {
                m.put("type", "Act");
                m.put("playerId", c.playerId());
                m.put("action", c.type().name());
                m.put("amount", c.amount());
            }
        }
        return m;
    }

    private static void put(Map<String, Object> m, String type, String playerId) {
        m.put("type", type);
        m.put("playerId", playerId);
    }

    private static Map<String, Object> event(TableEvent event) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", event.getClass().getSimpleName());
        switch (event) {
            case PlayerSatDown e -> {
                m.put("seat", e.seat());
                m.put("playerId", e.playerId());
                m.put("name", e.name());
                m.put("stack", e.stack());
            }
            case PlayerStoodUp e -> {
                m.put("seat", e.seat());
                m.put("playerId", e.playerId());
                m.put("stack", e.stack());
            }
            case PlayerSatOut e -> m.put("seat", e.seat());
            case PlayerSatIn e -> m.put("seat", e.seat());
            case HandStarted e -> {
                m.put("handNumber", e.handNumber());
                m.put("buttonSeat", e.buttonSeat());
                m.put("seats", e.seats());
            }
            case ForcedBetPosted e -> {
                m.put("seat", e.seat());
                m.put("bet", e.type().name());
                m.put("amount", e.amount());
                m.put("allIn", e.allIn());
            }
            case HoleCardsDealt e -> {
                m.put("seat", e.seat());
                m.put("cards", codes(e.cards()));
            }
            case ActionRequired e -> {
                LegalActions l = e.legal();
                m.put("seat", l.seat());
                m.put("canCheck", l.canCheck());
                m.put("callAmount", l.callAmount());
                m.put("canRaise", l.canRaise());
                m.put("minRaiseTo", l.minRaiseTo());
                m.put("maxRaiseTo", l.maxRaiseTo());
            }
            case ActionTaken e -> {
                m.put("seat", e.seat());
                m.put("action", e.type().name());
                m.put("added", e.added());
                m.put("streetBet", e.streetBet());
                m.put("stackAfter", e.stackAfter());
            }
            case UncalledBetReturned e -> {
                m.put("seat", e.seat());
                m.put("amount", e.amount());
            }
            case StreetDealt e -> {
                m.put("street", e.street().name());
                m.put("cards", codes(e.cards()));
                m.put("board", codes(e.board()));
            }
            case HandShown e -> {
                m.put("seat", e.seat());
                m.put("cards", codes(e.cards()));
                m.put("hand", hand(e.hand()));
            }
            case HandMucked e -> m.put("seat", e.seat());
            case CardsShown e -> {
                m.put("handNumber", e.handNumber());
                m.put("seat", e.seat());
                m.put("cards", codes(e.cards()));
                m.put("hand", e.hand() == null ? null : hand(e.hand()));
            }
            case PotAwarded e -> {
                m.put("potIndex", e.potIndex());
                m.put("amount", e.amount());
                m.put("eligibleSeats", e.eligibleSeats());
                m.put("winnings", pairs(e.winnings()));
            }
            case HandEnded e -> {
                m.put("handNumber", e.handNumber());
                m.put("stacks", pairs(e.stacks()));
            }
        }
        return m;
    }

    /** A map as [[seat, chips], ...] in its own order (which decides who gets odd chips). */
    private static List<List<Long>> pairs(Map<Integer, Long> map) {
        List<List<Long>> list = new ArrayList<>();
        map.forEach((k, v) -> list.add(List.of((long) k, v)));
        return list;
    }

    private static Map<String, Object> hand(EvaluatedHand hand) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rank", hand.rank().name());
        m.put("bestFive", codes(hand.bestFive()));
        m.put("tiebreakers", hand.tiebreakers().stream().map(Rank::label).toList());
        return m;
    }

    private static List<String> codes(List<Card> cards) {
        return cards.stream().map(Card::code).toList();
    }

    // -------------------------------------------------------------------------------------------
    // Cards
    // -------------------------------------------------------------------------------------------

    private static List<Card> fullDeck() {
        List<Card> deck = new ArrayList<>(52);
        for (Suit suit : Suit.values()) {
            for (Rank rank : Rank.values()) {
                deck.add(new Card(rank, suit));
            }
        }
        return deck;
    }

    private static List<Card> shuffled(Random random) {
        List<Card> deck = fullDeck();
        Collections.shuffle(deck, random);
        return deck;
    }

    /** {@code fixed} plus random other cards up to {@code size}, in random order. */
    private static List<Card> deal(Random random, int size, List<Card> fixed) {
        List<Card> cards = new ArrayList<>(fixed);
        for (Card c : shuffled(random)) {
            if (cards.size() == size) {
                break;
            }
            if (!cards.contains(c)) {
                cards.add(c);
            }
        }
        Collections.shuffle(cards, random);
        return cards;
    }

    private static Suit suit(Random random) {
        return Suit.values()[random.nextInt(4)];
    }

    private static List<Card> straightFlush(Random random) {
        Suit suit = suit(random);
        int high = 3 + random.nextInt(10); // FIVE (wheel) .. ACE
        List<Card> cards = new ArrayList<>();
        for (int r = high; r > high - 5; r--) {
            cards.add(new Card(Rank.values()[r < 0 ? Rank.ACE.ordinal() : r], suit));
        }
        return cards;
    }

    private static List<Card> quads(Random random) {
        Rank rank = Rank.values()[random.nextInt(13)];
        List<Card> cards = new ArrayList<>();
        for (Suit s : Suit.values()) {
            cards.add(new Card(rank, s));
        }
        return cards;
    }

    private static List<Card> twoTrips(Random random) {
        int a = random.nextInt(13);
        int b = (a + 1 + random.nextInt(12)) % 13;
        List<Card> cards = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            cards.add(new Card(Rank.values()[a], Suit.values()[i]));
            cards.add(new Card(Rank.values()[b], Suit.values()[i + 1]));
        }
        return cards;
    }

    private static List<Card> wheel(Random random) {
        List<Card> cards = new ArrayList<>();
        for (Rank r : List.of(Rank.ACE, Rank.TWO, Rank.THREE, Rank.FOUR, Rank.FIVE)) {
            cards.add(new Card(r, suit(random)));
        }
        return cards;
    }

    private static List<Card> flushCards(Random random) {
        Suit suit = suit(random);
        List<Rank> ranks = new ArrayList<>(List.of(Rank.values()));
        Collections.shuffle(ranks, random);
        List<Card> cards = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            cards.add(new Card(ranks.get(i), suit));
        }
        return cards;
    }
}
