package com.poker.holdem.table;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.table.bots.BotBrain;
import com.poker.holdem.table.practice.BotDifficulty;
import com.poker.holdem.table.practice.PracticeHandLog.StoredAction;
import com.poker.holdem.table.practice.PracticeHandLog.StoredHand;
import com.poker.holdem.table.practice.PracticeHandLog.StoredSeat;
import com.poker.holdem.table.practice.PracticeHandLog;
import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plays bot-vs-bot hands on the real engine and writes them in the training export's shape
 * ({@code training/scripts/export-hands.sh}, source "botmatch"), for the model's head start when
 * there are no recorded hands at hand, as on GitHub Actions. Tables of 2 to 6 bots of every
 * difficulty and style, 100 big blinds deep.
 *
 * <p>Runs only when asked: {@code -DbotHands.out=../../training/data/bot-hands.jsonl}
 * ({@code -DbotHands.count=20000}, {@code -DbotHands.seed=1}).
 */
@EnabledIfSystemProperty(named = "botHands.out", matches = ".+")
class BotHandsExport {

    private static final long SMALL_BLIND = 5;
    private static final long BIG_BLIND = 10;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final BotDifficulty[] DIFFICULTIES = {
        BotDifficulty.HARD, BotDifficulty.HARD, BotDifficulty.MEDIUM, BotDifficulty.EASY
    };

    private record Bot(BotDifficulty difficulty, int style, BotPolicy policy) {}

    @Test
    void writeBotHands() throws Exception {
        Path out = Path.of(System.getProperty("botHands.out"));
        int count = Integer.getInteger("botHands.count", 20_000);
        Random random = new Random(Long.getLong("botHands.seed", 1L));
        Files.createDirectories(out.toAbsolutePath().getParent());
        int written = 0;
        try (BufferedWriter w = Files.newBufferedWriter(out)) {
            while (written < count) {
                StoredHand hand = playOne(random);
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("source", "botmatch");
                line.put("hand", hand);
                w.write(JSON.writeValueAsString(line));
                w.newLine();
                written++;
            }
        }
        System.out.printf("Wrote %,d bot hands to %s%n", written, out);
        assertThat(written).isEqualTo(count);
    }

    private static StoredHand playOne(Random random) {
        int n = 2 + random.nextInt(5);
        List<Bot> bots = new ArrayList<>();
        List<TableEngine.SeatSnapshot> seats = new ArrayList<>();
        for (int s = 0; s < n; s++) {
            BotDifficulty d = DIFFICULTIES[random.nextInt(DIFFICULTIES.length)];
            int style = random.nextInt(101);
            bots.add(new Bot(d, style, d.policy(style)));
            seats.add(new TableEngine.SeatSnapshot(s, "b" + s, "B" + s, 100 * BIG_BLIND, false));
        }
        TableEngine.Snapshot before = new TableEngine.Snapshot(random.nextInt(n), 0, seats);
        TableEngine engine = TableEngine.restore(new TableConfig(SMALL_BLIND, BIG_BLIND, 0, n), before);
        HandRecorder recorder = new HandRecorder(0, before, Instant.EPOCH);
        Deck deck = new Deck();
        deck.shuffle(random);
        List<Card> order = new ArrayList<>();
        while (deck.remaining() > 0) {
            order.add(deck.deal());
        }
        engine.apply(new Command.StartHand(order)).forEach(recorder::on);
        while (engine.isHandRunning()) {
            String id = engine.playerToAct().orElseThrow();
            Bot bot = bots.get(Integer.parseInt(id.substring(1)));
            LegalActions legal = engine.legalActions(id).orElseThrow();
            BotPolicy.Move move = bot.policy().decide(engine.view(id), legal, random);
            List<TableEvent> events = engine.apply(new Command.Act(id, move.type(), move.amount()));
            events.forEach(recorder::on);
        }
        HandRecord hand = recorder.finish(Instant.EPOCH, engine.snapshot());

        List<StoredSeat> stored = new ArrayList<>();
        for (HandRecord.PlayerRecord p : hand.players()) {
            Bot bot = bots.get(p.seat());
            stored.add(new StoredSeat(p.seat(), false, bot.difficulty(), bot.style(), BotBrain.RULES, 0,
                    p.startingStack(), p.endingStack(), p.holeCards().stream().map(Card::code).toList(),
                    p.outcome() == null ? null : p.outcome().name(),
                    p.handRank() == null ? null : p.handRank().name()));
        }
        List<StoredAction> actions = hand.actions().stream()
                .map(a -> new StoredAction(a.seat(), a.street() == null ? null : a.street().name(), a.type().name(),
                        a.amount(), a.streetTotal()))
                .toList();
        return new StoredHand(PracticeHandLog.FORMAT, SMALL_BLIND, BIG_BLIND, "botmatch", hand.buttonSeat(),
                hand.board().stream().map(Card::code).toList(), stored, actions);
    }
}
