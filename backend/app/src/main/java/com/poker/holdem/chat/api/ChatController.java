package com.poker.holdem.chat.api;

import com.poker.holdem.persistence.entity.Avatar;
import io.github.sanathupadhya.chat.ChatMutes;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Table chat mutes: the players whose chat you don't want to see, at any table. The chat itself
 * goes over the table socket ({@code /ws}). Changes answer with the whole muted list. The mutes
 * are chat-starter's {@link ChatMutes}; its own endpoint is off ({@code chat.web: false}) so these
 * answers keep the game's avatar type.
 */
@RestController
@RequestMapping("/api/chat/mutes")
public class ChatController {

    private final ChatMutes mutes;

    public ChatController(ChatMutes mutes) {
        this.mutes = mutes;
    }

    /** The players you muted, most recent first. */
    @GetMapping
    public List<MutedPlayerResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return muted(userId(jwt));
    }

    /** Players whose username starts with {@code q} (2+ letters), each with whether you muted them. */
    @GetMapping("/search")
    public List<MuteSearchResultResponse> search(@AuthenticationPrincipal Jwt jwt, @RequestParam String q) {
        return mutes.search(userId(jwt), q).stream()
                .map(f -> new MuteSearchResultResponse(f.username(), avatar(f.avatar()), f.muted()))
                .toList();
    }

    /** Mutes a player (404 if there's no such player, 400 for yourself, 409 at the limit). */
    @PutMapping("/{username}")
    public List<MutedPlayerResponse> mute(@AuthenticationPrincipal Jwt jwt, @PathVariable String username) {
        UUID me = userId(jwt);
        mutes.mute(me, username);
        return muted(me);
    }

    /** Unmutes a player. */
    @DeleteMapping("/{username}")
    public List<MutedPlayerResponse> unmute(@AuthenticationPrincipal Jwt jwt, @PathVariable String username) {
        UUID me = userId(jwt);
        mutes.unmute(me, username);
        return muted(me);
    }

    private List<MutedPlayerResponse> muted(UUID me) {
        return mutes.list(me).stream()
                .map(m -> new MutedPlayerResponse(m.username(), avatar(m.avatar()), m.mutedAt()))
                .toList();
    }

    private static Avatar avatar(String value) {
        return value == null ? null : Avatar.valueOf(value);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
