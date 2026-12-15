package com.poker.holdem.admin;

import com.poker.holdem.admin.InviteResponses.AdminInvitesResponse;
import com.poker.holdem.admin.InviteResponses.AdminPlayerInvitesResponse;
import com.poker.holdem.admin.InviteResponses.AllowInviteResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin › Invites and the player page's Invites section (Admin role, see SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
public class AdminInvitesController {

    private final AdminInvites adminInvites;

    public AdminInvitesController(AdminInvites adminInvites) {
        this.adminInvites = adminInvites;
    }

    /** Held bonuses, this month's top inviters and paused invite codes. */
    @GetMapping("/invites")
    public AdminInvitesResponse invites(@AuthenticationPrincipal Jwt jwt) {
        return adminInvites.overview(adminId(jwt));
    }

    /**
     * Lets a held bonus through: paid now if the player already has the hands (the monthly cap
     * still applies), else it waits for them. Returns its new state and the updated tab. 404 for no such invite, 409
     * if it isn't held or it's your own invite.
     */
    @PostMapping("/invites/{id}/allow")
    public AllowInviteResponse allowInvite(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                                           @Valid @RequestBody InviteDecisionRequest request) {
        String state = adminInvites.allow(adminId(jwt), id, request.reason());
        return new AllowInviteResponse(state, adminInvites.overview(adminId(jwt)));
    }

    /** Refuses a held bonus, with a required reason. Returns the updated tab. 404/409 as for allow. */
    @PostMapping("/invites/{id}/deny")
    public AdminInvitesResponse denyInvite(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                                           @Valid @RequestBody AdminReasonRequest request) {
        adminInvites.deny(adminId(jwt), id, request.reason());
        return adminInvites.overview(adminId(jwt));
    }

    /** One player's invites: their code, who invited them, who they invited. 404 if no live account. */
    @GetMapping("/users/{username}/invites")
    public AdminPlayerInvitesResponse playerInvites(@PathVariable String username) {
        return adminInvites.forPlayer(username);
    }

    /** Gives the player a new invite code; their old link stops working. */
    @PostMapping("/users/{username}/invite-code/reset")
    public AdminPlayerInvitesResponse resetInviteCode(@AuthenticationPrincipal Jwt jwt, @PathVariable String username,
                                                      @Valid @RequestBody InviteDecisionRequest request) {
        return adminInvites.resetCode(adminId(jwt), username, request.reason());
    }

    /** Lets a paused invite code work again. 409 if it isn't paused or it's your own. */
    @PostMapping("/users/{username}/invite-code/unpause")
    public AdminPlayerInvitesResponse unpauseInviteCode(@AuthenticationPrincipal Jwt jwt,
                                                        @PathVariable String username,
                                                        @Valid @RequestBody InviteDecisionRequest request) {
        return adminInvites.unpause(adminId(jwt), username, request.reason());
    }

    private static UUID adminId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
