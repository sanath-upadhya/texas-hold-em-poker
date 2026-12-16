package io.github.sanathupadhya.chat;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Chat, under {@code chat}.
 *
 * @param maxLength most characters in one message (1 to 500)
 * @param burstMessages a player sends at most this many messages per {@code burstWindow}
 * @param burstWindow see {@code burstMessages}
 * @param historySize most earlier messages {@link Chat#recent} gives
 * @param historyWindow only messages this recent are in {@link Chat#recent}
 * @param retention messages are deleted after this long
 * @param maxMutes most players one player can mute
 * @param web false = no REST API for mutes; use {@link ChatMutes} yourself
 */
@ConfigurationProperties("chat")
public record ChatProperties(Integer maxLength, Integer burstMessages, Duration burstWindow, Integer historySize,
                             Duration historyWindow, Duration retention, Integer maxMutes, Boolean web) {

    /** The column holds this many characters. */
    public static final int MAX_STORED_LENGTH = 500;

    public ChatProperties {
        maxLength = maxLength == null ? 200 : maxLength;
        burstMessages = burstMessages == null ? 5 : burstMessages;
        burstWindow = burstWindow == null ? Duration.ofSeconds(10) : burstWindow;
        historySize = historySize == null ? 50 : historySize;
        historyWindow = historyWindow == null ? Duration.ofHours(2) : historyWindow;
        retention = retention == null ? Duration.ofDays(7) : retention;
        maxMutes = maxMutes == null ? 500 : maxMutes;
        web = web == null || web;
        if (maxLength < 1 || maxLength > MAX_STORED_LENGTH) {
            throw new IllegalArgumentException("chat.max-length must be 1 to " + MAX_STORED_LENGTH);
        }
        if (burstMessages < 1 || burstWindow.toMillis() < 1 || historySize < 0 || maxMutes < 1
                || retention.compareTo(historyWindow) < 0) {
            throw new IllegalArgumentException("chat: limits must be positive and retention at least"
                    + " history-window");
        }
    }

    /** All the defaults. */
    public static ChatProperties defaults() {
        return new ChatProperties(null, null, null, null, null, null, null, null);
    }
}
