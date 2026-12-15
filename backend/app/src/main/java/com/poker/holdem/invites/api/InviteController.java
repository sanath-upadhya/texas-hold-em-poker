package com.poker.holdem.invites.api;

import com.poker.holdem.invites.InviteBonuses;
import com.poker.holdem.invites.InviteProperties;
import com.poker.holdem.invites.Invites;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Invites for people who don't play yet: your own invite link and who joined through it, and (no
 * login needed) who an invite code is from, for the sign-up page.
 */
@RestController
public class InviteController {

    private final Invites invites;
    private final InviteBonuses bonuses;
    private final Clock clock;

    public InviteController(Invites invites, InviteBonuses bonuses, Clock clock) {
        this.invites = invites;
        this.bonuses = bonuses;
        this.clock = clock;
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

    /** Lobby notices: who joined through your invites, and bonuses paid, until dismissed. */
    @GetMapping("/api/invites/notices")
    public InviteNoticesResponse inviteNotices(@AuthenticationPrincipal Jwt jwt) {
        InviteProperties props = bonuses.properties();
        return new InviteNoticesResponse(invites.notices(userId(jwt)).stream()
                .map(n -> new InviteNoticeResponse(n.kind(), n.username(), n.avatar(), n.at(), n.chips()))
                .toList(), bonusChips(props), props.handsNeeded());
    }

    /** Dismisses all your invite notices. */
    @PostMapping("/api/invites/notices/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismissInviteNotices(@AuthenticationPrincipal Jwt jwt) {
        invites.dismissNotices(userId(jwt));
    }

    private InvitesResponse response(UUID me, String code) {
        InviteProperties props = bonuses.properties();
        List<JoinedPlayerResponse> joined = invites.joined(me).stream()
                .map(j -> new JoinedPlayerResponse(j.username(), j.avatar(), j.joinedAt(),
                        j.source() == Invites.Source.TABLE, j.state(),
                        // Why one is held stays with the admins.
                        j.state().equals("HELD") ? null : j.reason(), j.hands(), j.bonusChips()))
                .toList();
        long earned = joined.stream().mapToLong(j -> j.bonusChips() == null ? 0 : j.bonusChips()).sum();
        Instant monthStart = YearMonth.from(clock.instant().atZone(ZoneOffset.UTC)).atDay(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant();
        return new InvitesResponse(code, joined, bonusChips(props), props.handsNeeded(), props.monthlyCap(),
                bonuses.paidSince(me, monthStart), earned, invites.pausedAt(me).isPresent());
    }

    private static long bonusChips(InviteProperties props) {
        return props.bonusEnabled() ? props.bonusChips() : 0;
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
