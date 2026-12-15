package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.engine.HandEvaluator;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class HandScoreTest {

    private static int score(String codes) {
        List<Card> cards = Card.fromCodes(codes);
        int[] ints = cards.stream().mapToInt(HandScore::encode).toArray();
        return HandScore.score(ints, ints.length);
    }

    @Test
    void ordersHandsLikeTheTablesEvaluator() {
        Random random = new Random(1);
        for (int i = 0; i < 50_000; i++) {
            Deck deck = new Deck();
            deck.shuffle(random);
            List<Card> a = new ArrayList<>();
            List<Card> b = new ArrayList<>();
            int size = 5 + random.nextInt(3);
            for (int c = 0; c < size; c++) {
                a.add(deck.deal());
                b.add(deck.deal());
            }
            int expected = Integer.signum(HandEvaluator.evaluate(a).compareTo(HandEvaluator.evaluate(b)));
            int[] ia = a.stream().mapToInt(HandScore::encode).toArray();
            int[] ib = b.stream().mapToInt(HandScore::encode).toArray();
            int actual = Integer.signum(Integer.compare(HandScore.score(ia, size), HandScore.score(ib, size)));
            assertThat(actual).as("%s vs %s", a, b).isEqualTo(expected);
        }
    }

    @Test
    void edgeCases() {
        assertThat(score("Ah2d3c4s5h9cKd")).as("the wheel is a straight").isGreaterThan(score("AhAdKcQsJh9c2d"));
        assertThat(score("6h2d3c4s5hAcKd")).as("six-high beats the wheel").isGreaterThan(score("Ah2d3c4s5h9cKd"));
        assertThat(score("AhAdAcKsKhKcQd")).as("two trips make a full house")
                .isEqualTo(score("AhAdAcKsKhQcJd"));
        assertThat(score("2h3h4h5h6h7h8d")).as("the higher straight flush")
                .isGreaterThan(score("2h3h4h5h6hKdKc"));
        assertThat(score("AhKhQhJh9h8h7h")).isEqualTo(score("AhKhQhJh9h2c3d"));
    }
}
