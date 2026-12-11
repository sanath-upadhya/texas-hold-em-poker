package com.poker.holdem.invites.api;

import java.util.List;

/**
 * Your invite code (the link is {@code /invite/{code}}) and who signed up through your invites,
 * newest first. The bonus rules: {@code bonusChips} per player who plays {@code handsNeeded} hands
 * (0 = bonuses are off), at most {@code monthlyCap} a month; {@code paidThisMonth} so far and
 * {@code earnedChips} in all.
 */
public record InvitesResponse(String code, List<JoinedPlayerResponse> joined, long bonusChips, int handsNeeded,
                              int monthlyCap, int paidThisMonth, long earnedChips) {}
