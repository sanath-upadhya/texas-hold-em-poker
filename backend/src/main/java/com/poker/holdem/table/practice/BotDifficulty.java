package com.poker.holdem.table.practice;

import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.SimpleBotPolicy;
import com.poker.holdem.table.bots.SmartBotPolicy;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * How well a practice bot plays. Easy plays plain hand-strength rules; Medium and Hard work out
 * their odds by simulating the deal ({@link SmartBotPolicy}), and Hard also reads ranges, plays
 * position, keeps the lead and sets traps.
 */
@Schema(enumAsRef = true)
public enum BotDifficulty {
    EASY("Easy", true),
    MEDIUM("Medium", true),
    HARD("Hard", true);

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
            case MEDIUM -> new SmartBotPolicy(SmartBotPolicy.Skill.MEDIUM, style);
            case HARD -> new SmartBotPolicy(SmartBotPolicy.Skill.HARD, style);
        };
    }
}
