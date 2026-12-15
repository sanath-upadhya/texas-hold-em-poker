package com.poker.holdem.table.bots.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.Card;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The model reads numbers the Python training code builds ({@code training/holdem/features.py});
 * {@link ModelFeatures} must build the same ones here or the model plays blind. Replays every hand
 * in {@code training/fixtures/features.jsonl} on the real engine and compares every decision's
 * features, legal actions and raise sizes. If this fails after changing features in Python, make
 * the same change in {@link ModelFeatures}.
 */
class ModelFeaturesParityTest {

    private static final Path FIXTURES = Path.of("..", "..", "training", "fixtures", "features.jsonl");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void buildsTheSameFeaturesAsTheTrainingCode() throws IOException {
        List<JsonNode> hands = fixtureHands();
        assertThat(hands).hasSizeGreaterThan(100);
        int decisions = 0;
        for (int h = 0; h < hands.size(); h++) {
            decisions += replay(h, hands.get(h));
        }
        assertThat(decisions).isGreaterThan(1000);
    }

    /** What a check gets for each decision in a fixture hand. */
    interface DecisionCheck {
        void check(String where, TableView view, LegalActions legal, JsonNode want);
    }

    static List<JsonNode> fixtureHands() throws IOException {
        List<JsonNode> hands = new ArrayList<>();
        for (String line : Files.readAllLines(FIXTURES)) {
            hands.add(JSON.readTree(line));
        }
        return hands;
    }

    private int replay(int handIndex, JsonNode hand) {
        return replay(handIndex, hand, (where, view, legal, want) -> {
            double[] features = ModelFeatures.of(view, legal);
            JsonNode wantFeatures = want.get("features");
            assertThat(features).as(where + " feature count").hasSize(wantFeatures.size());
            for (int i = 0; i < features.length; i++) {
                assertThat(features[i]).as(where + " feature " + i).isCloseTo(wantFeatures.get(i).asDouble(), within(1e-9));
            }
            boolean[] mask = ModelFeatures.legalMask(legal);
            for (int a = 0; a < ModelFeatures.ACTIONS; a++) {
                assertThat(mask[a]).as(where + " mask " + a).isEqualTo(want.get("mask").get(a).asBoolean());
                if (a >= ModelFeatures.RAISE_MIN && legal.canRaise()) {
                    assertThat(ModelFeatures.raiseTo(view, legal, a)).as(where + " raise " + a)
                            .isEqualTo(want.get("raiseTo").get(a).asLong());
                }
            }
        });
    }

    /** Replays a fixture hand on the real engine, calling {@code check} at every decision. */
    static int replay(int handIndex, JsonNode hand, DecisionCheck check) {
        assertThat(hand.get("featureVersion").asInt()).isEqualTo(ModelFeatures.VERSION);
        int maxSeats = hand.get("maxSeats").asInt();
        TableConfig config = new TableConfig(hand.get("smallBlind").asLong(), hand.get("bigBlind").asLong(),
                hand.get("ante").asLong(), maxSeats);
        List<TableEngine.SeatSnapshot> seats = new ArrayList<>();
        for (JsonNode s : hand.get("seats")) {
            int seat = s.get("seat").asInt();
            seats.add(new TableEngine.SeatSnapshot(seat, "p" + seat, "P" + seat, s.get("stack").asLong(),
                    s.get("sittingOut").asBoolean()));
        }
        // The engine moves the button on to the next seat with chips, so start one seat before it.
        int before = Math.floorMod(hand.get("button").asInt() - 1, maxSeats);
        TableEngine engine = TableEngine.restore(config, new TableEngine.Snapshot(before, 0, seats));
        List<Card> deck = new ArrayList<>();
        hand.get("deck").forEach(c -> deck.add(Card.fromCode(c.asString())));
        engine.apply(new Command.StartHand(deck));

        int d = 0;
        for (JsonNode want : hand.get("decisions")) {
            String where = "hand " + handIndex + " decision " + d;
            String id = engine.playerToAct().orElseThrow(() -> new AssertionError(where + ": nobody to act"));
            LegalActions legal = engine.legalActions(id).orElseThrow();
            assertThat(legal.seat()).as(where + " seat").isEqualTo(want.get("seat").asInt());
            check.check(where, engine.view(id), legal, want);
            ActionType type = ActionType.valueOf(want.get("action").asString());
            engine.apply(new Command.Act(id, type, want.get("amount").asLong()));
            d++;
        }
        assertThat(engine.isHandRunning()).as("hand " + handIndex + " ended").isFalse();
        return d;
    }
}
