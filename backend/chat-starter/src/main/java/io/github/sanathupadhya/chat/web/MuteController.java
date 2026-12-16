package io.github.sanathupadhya.chat.web;

import io.github.sanathupadhya.chat.ChatMutes;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Chat mutes: the players whose messages you don't want to see, in any room. Changes answer with
 * the whole muted list.
 *
 * <p>Needs a signed-in user whose principal name is their user id (a UUID), as with a JWT whose
 * {@code sub} is the id; the app's security decides who may call it.
 */
@RestController
@RequestMapping("/api/chat/mutes")
public class MuteController {

    /** A player you muted, and since when; {@code avatar} is the host's key. */
    public record MutedPlayerResponse(String username, String avatar, Instant mutedAt) {}

    /** A player found by username, with whether you muted them. */
    public record MuteSearchResultResponse(String username, String avatar, boolean muted) {}

    private final ChatMutes mutes;

    public MuteController(ChatMutes mutes) {
        this.mutes = mutes;
    }

    /** The players you muted, most recent first. */
    @GetMapping
    public List<MutedPlayerResponse> list(Principal principal) {
        return muted(userId(principal));
    }

    /** Players whose username starts with {@code q} (2+ letters), each with whether you muted them. */
    @GetMapping("/search")
    public List<MuteSearchResultResponse> search(Principal principal, @RequestParam String q) {
        return mutes.search(userId(principal), q).stream()
                .map(f -> new MuteSearchResultResponse(f.username(), f.avatar(), f.muted()))
                .toList();
    }

    /** Mutes a player (404 if there's no such player, 400 for yourself, 409 at the limit). */
    @PutMapping("/{username}")
    public List<MutedPlayerResponse> mute(Principal principal, @PathVariable String username) {
        UUID me = userId(principal);
        mutes.mute(me, username);
        return muted(me);
    }

    /** Unmutes a player. */
    @DeleteMapping("/{username}")
    public List<MutedPlayerResponse> unmute(Principal principal, @PathVariable String username) {
        UUID me = userId(principal);
        mutes.unmute(me, username);
        return muted(me);
    }

    private List<MutedPlayerResponse> muted(UUID me) {
        return mutes.list(me).stream()
                .map(m -> new MutedPlayerResponse(m.username(), m.avatar(), m.mutedAt()))
                .toList();
    }

    private static UUID userId(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
