package com.poker.holdem.table.practice;

import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.SimpleBotPolicy;
import io.swagger.v3.oas.annotations.media.Schema;

/** How well a practice bot plays. Medium and Hard come later; until then they can't be picked. */
@Schema(enumAsRef = true)
public enum BotDifficulty {
    EASY("Easy", true),
    MEDIUM("Medium", false),
    HARD("Hard", false);

    private final String displayName;
    private final boolean available;

    BotDifficulty(String displayName, boolean available) {
        this.displayName = displayName;
        this.available = available;
    }

    public String displayName() {
        return displayName;
    }

    /** False for difficulties that aren't built yet. */
    public boolean available() {
        return available;
    }

    /** A bot of this difficulty with the given style (0 cautious .. 100 aggressive). */
    public BotPolicy policy(int style) {
        return switch (this) {
            case EASY -> new SimpleBotPolicy(style);
            case MEDIUM, HARD -> throw new IllegalStateException(displayName + " bots aren't available yet");
        };
    }
}
