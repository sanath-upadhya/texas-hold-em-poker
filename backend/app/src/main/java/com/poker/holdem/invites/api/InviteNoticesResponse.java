package com.poker.holdem.invites.api;

import java.util.List;

/**
 * The lobby's invite notices, newest first, with the bonus rules for the wording ({@code bonusChips}
 * 0 = bonuses are off).
 */
public record InviteNoticesResponse(List<InviteNoticeResponse> notices, long bonusChips, int handsNeeded) {}
