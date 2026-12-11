package com.poker.holdem.invites.api;

import java.util.List;

/** Your invite code (the link is {@code /invite/{code}}) and who signed up through your invites, newest first. */
public record InvitesResponse(String code, List<JoinedPlayerResponse> joined) {}
