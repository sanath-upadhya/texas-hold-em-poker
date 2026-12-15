package com.poker.holdem.admin;

import java.time.Instant;
import java.util.List;

/** What Admin › Invites and the player page's Invites section show. */
public final class InviteResponses {

    private InviteResponses() {}

    /**
     * The Invites tab.
     *
     * @param held invite bonuses waiting for an admin, oldest first
     * @param topInviters this calendar month's (UTC) inviters with the most sign-ups, most first
     * @param pausedCodes personal invite codes paused for bringing too many sign-ups at once, newest first
     * @param bonusChips the bonus per invite (0 = bonuses are off)
     */
    public record AdminInvitesResponse(List<HeldInviteResponse> held, List<TopInviterResponse> topInviters,
                                       List<PausedCodeResponse> pausedCodes, long bonusChips, int handsNeeded,
                                       int monthlyCap, int codePauseSignUps) {}

    /**
     * A held invite bonus.
     *
     * @param id the invite's id (for allow and deny)
     * @param inviter who would get the bonus
     * @param player who signed up
     * @param reason SAME_IP (signed up from the inviter's last login address) or MANY_FROM_IP
     * @param hands hands the player has played that count, at most the hands needed
     * @param table whether they came through a private table's link
     * @param self the inviter is the admin looking (they can't decide their own)
     */
    public record HeldInviteResponse(String id, String inviter, String player, Instant joinedAt, String reason,
                                     int hands, boolean table, boolean self) {}

    /**
     * After allowing a held bonus.
     *
     * @param state the invite's new state: PAID (paid now), WAITING (paid once the hands are
     *              played), EXPIRED or NOT_PAID (monthly limit, or an account is gone)
     * @param invites the updated tab
     */
    public record AllowInviteResponse(String state, AdminInvitesResponse invites) {}

    /** An inviter's month: sign-ups through their invites, bonuses paid and their chips. */
    public record TopInviterResponse(String username, int signUps, int paid, long chips) {}

    /** A paused personal code: when, and how many sign-ups it brought in the window before. */
    public record PausedCodeResponse(String username, Instant pausedAt, int signUps) {}

    /**
     * One player's invites on their admin page.
     *
     * @param code their personal code, null if they never looked at it
     * @param pausedAt when their code was paused; null if it isn't
     * @param invitedBy who invited them, null if they signed up on their own
     * @param invites who signed up through their invites, newest first
     */
    public record AdminPlayerInvitesResponse(String code, Instant pausedAt, InvitedByResponse invitedBy,
                                             List<AdminInviteeResponse> invites, int paidThisMonth,
                                             int monthlyCap, long earnedChips, int handsNeeded) {}

    /** Who invited the player, and what became of that invite's bonus. */
    public record InvitedByResponse(String username, boolean table, Instant joinedAt, String state,
                                    String reason) {}

    /**
     * Someone the player invited.
     *
     * @param decidedBy the admin who allowed or denied a held bonus, null otherwise
     */
    public record AdminInviteeResponse(String id, String username, Instant joinedAt, boolean table, String state,
                                       String reason, int hands, Long bonusChips, String decidedBy) {}
}
