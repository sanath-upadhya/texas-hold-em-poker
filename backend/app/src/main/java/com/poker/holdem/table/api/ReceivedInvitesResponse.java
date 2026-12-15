package com.poker.holdem.table.api;

import java.util.List;

/**
 * Invites waiting for your answer, newest first, and how often to ask again for new ones
 * ({@code app.private-tables.invite-poll-interval}).
 */
public record ReceivedInvitesResponse(long pollSeconds, List<ReceivedInviteResponse> invites) {}
