package com.poker.holdem.table.bots;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.PlayerStatus;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.practice.BotDifficulty;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The real Hard bots for the model's training (training/holdem/hard_bots.py), so the model learns
 * against exactly the bots its acceptance match plays, with no copy of them to keep in step.
 *
 * <p>Reads one decision per line on stdin and answers one move per line on stdout; an empty line
 * flushes the answers so far. A decision is {@code {"id", "style", "view", "legal"}}: {@code id}
 * names one bot in one hand (a bot remembers, within the hand, whether it raised before the
 * flop), {@code view} is what that seat sees, in the training engine's terms. A move is
 * {@code {"action": "RAISE", "amount": 300}} ("raise to" for BET and RAISE, else 0).
 *
 * <p>Run with {@code java -cp <test classpath> com.poker.holdem.table.bots.HardBotServer [seed]}.
 * The bots play on their Rules numbers, as in the acceptance match on GitHub.
 */
public final class HardBotServer {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Far more than the hands a trainer has running at once, so a live bot is never dropped. */
    private static final int MAX_BOTS = 20_000;

    private final Random random;
    private final Map<Long, BotPolicy> bots = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, BotPolicy> eldest) {
            return size() > MAX_BOTS;
        }
    };

    public HardBotServer(long seed) {
        this.random = new Random(seed);
    }

    public static void main(String[] args) throws IOException {
        HardBotServer server = new HardBotServer(args.length > 0 ? Long.parseLong(args[0]) : 1L);
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        BufferedWriter out = new BufferedWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8));
        String line;
        while ((line = in.readLine()) != null) {
            if (line.isBlank()) {
                out.flush();
                continue;
            }
            out.write(server.handle(line));
            out.newLine();
        }
        out.flush();
    }

    /** One decision in, one move out (both JSON). */
    public String handle(String line) {
        JsonNode d = JSON.readTree(line);
        long id = d.get("id").asLong();
        int style = d.get("style").asInt();
        BotPolicy bot = bots.computeIfAbsent(id, k -> BotDifficulty.HARD.policy(style));
        JsonNode l = d.get("legal");
        LegalActions legal = new LegalActions(l.get("seat").asInt(), l.get("canCheck").asBoolean(),
                l.get("callAmount").asLong(), l.get("canRaise").asBoolean(), l.get("minRaiseTo").asLong(),
                l.get("maxRaiseTo").asLong());
        BotPolicy.Move move = bot.decide(view(d.get("view"), legal), legal, random);
        return "{\"action\":\"" + move.type().name() + "\",\"amount\":" + move.amount() + "}";
    }

    private static TableView view(JsonNode v, LegalActions legal) {
        List<TableView.SeatView> seats = new ArrayList<>();
        for (JsonNode s : v.get("seats")) {
            JsonNode status = s.get("status");
            seats.add(new TableView.SeatView(s.get("seat").asInt(), "p" + s.get("seat").asInt(),
                    "P" + s.get("seat").asInt(), s.get("stack").asLong(), false,
                    status == null || status.isNull() ? null : PlayerStatus.valueOf(status.asString()),
                    s.get("streetBet").asLong(), cards(s.get("hole"))));
        }
        return new TableView(v.get("hand").asInt(), v.get("button").asInt(),
                BettingRound.valueOf(v.get("street").asString()), cards(v.get("board")), v.get("pot").asLong(),
                v.get("currentBet").asLong(), legal.seat(), seats, Optional.of(legal), false);
    }

    private static List<Card> cards(JsonNode codes) {
        List<Card> out = new ArrayList<>();
        if (codes != null) {
            for (JsonNode c : codes) {
                out.add(Card.fromCode(c.asString()));
            }
        }
        return out;
    }
}
