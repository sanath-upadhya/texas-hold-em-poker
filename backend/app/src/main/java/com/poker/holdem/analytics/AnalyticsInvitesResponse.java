package com.poker.holdem.analytics;

/**
 * Invites on the Analytics tab.
 *
 * @param signUps  accounts created through an invite in the range (part of the range's sign-ups)
 * @param paid     invite bonuses paid in the range
 * @param chipsPaid their chips
 * @param notPaid  invite bonuses decided against in the range (self-invite, cap, denied, accounts gone)
 * @param heldNow  invite bonuses waiting for an admin right now (Admin › Invites)
 */
public record AnalyticsInvitesResponse(long signUps, long paid, long chipsPaid, long notPaid, long heldNow) {
}
