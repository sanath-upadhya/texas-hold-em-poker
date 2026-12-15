package com.poker.holdem.table.bots;

import java.util.function.Supplier;

/**
 * A bot that decides with {@link BotParams}. It asks its source for the numbers at the start of
 * each hand and keeps them for the whole hand, so a change never lands mid-hand.
 */
public interface ParameterizedBot {

    /** The numbers this bot plays its current (or last) hand with. */
    BotParams params();

    /** Keeps one hand's numbers: asks {@code source} again only when the hand number changes. */
    final class PerHand {
        private final Supplier<BotParams> source;
        private int hand = Integer.MIN_VALUE;
        private BotParams params;

        public PerHand(Supplier<BotParams> source) {
            this.source = source;
            this.params = source.get();
        }

        public BotParams forHand(int handNumber) {
            if (handNumber != hand) {
                hand = handNumber;
                params = source.get();
            }
            return params;
        }

        public BotParams current() {
            return params;
        }
    }
}
