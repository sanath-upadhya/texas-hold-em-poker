package com.poker.holdem.invites.api;

import com.poker.holdem.invites.Invites;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Invites for people who don't play yet: your own invite link and who joined through it, and (no
 * login needed) who an invite code is from, for the sign-up page.
 */
@RestController
public class InviteController {

    private final Invites invites;

    public InviteController(Invites invites) {
        this.invites = invites;
    }

    /**
     * Who invites you with this code: a player's own code or a private table's (404 if it doesn't
     * work, for example replaced, or the table closed). No login needed.
     */
    @GetMapping("/api/invite-codes/{code}")
    public InviterResponse lookupInvite(@PathVariable String code) {
        Invites.Inviter inviter = invites.lookup(code)
                .orElseThrow(() -> new NoSuchElementException("This invite doesn't work anymore"));
        return new InviterResponse(inviter.username(), inviter.avatar(), inviter.tableName());
    }

    /** Your invite code (made the first time) and who signed up through your invites. */
    @GetMapping("/api/invites")
    public InvitesResponse myInvites(@AuthenticationPrincipal Jwt jwt) {
        UUID me = userId(jwt);
        return response(me, invites.codeFor(me));
    }

    /** A new invite code; links with the old one stop working. */
    @PostMapping("/api/invites/code")
    public InvitesResponse newPersonalInviteCode(@AuthenticationPrincipal Jwt jwt) {
        UUID me = userId(jwt);
        return response(me, invites.newCode(me));
    }

    private InvitesResponse response(UUID me, String code) {
        return new InvitesResponse(code, invites.joined(me).stream()
                .map(j -> new JoinedPlayerResponse(j.username(), j.avatar(), j.joinedAt(),
                        j.source() == Invites.Source.TABLE))
                .toList());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
