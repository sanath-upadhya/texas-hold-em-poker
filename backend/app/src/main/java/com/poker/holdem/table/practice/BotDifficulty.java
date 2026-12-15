package com.poker.holdem.table.practice;

import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.SimpleBotPolicy;
import com.poker.holdem.table.bots.BotParams;
import com.poker.holdem.table.bots.SmartBotPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.function.Supplier;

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

    /** The numbers this difficulty shipped with (the Rules brain). */
    public BotParams rules() {
        return switch (this) {
            case EASY -> BotParams.easy();
            case MEDIUM -> BotParams.medium();
            case HARD -> BotParams.hard();
        };
    }

    /** A bot of this difficulty with the given style (0 cautious .. 100 aggressive), on its Rules numbers. */
    public BotPolicy policy(int style) {
        return policy(style, this::rules);
    }

    /** A bot of this difficulty and style that plays each hand with the numbers {@code params} gives. */
    public BotPolicy policy(int style, Supplier<BotParams> params) {
        return switch (this) {
            case EASY -> new SimpleBotPolicy(style, params);
            case MEDIUM -> new SmartBotPolicy(SmartBotPolicy.Skill.MEDIUM, style, params);
            case HARD -> new SmartBotPolicy(SmartBotPolicy.Skill.HARD, style, params);
        };
    }
}
