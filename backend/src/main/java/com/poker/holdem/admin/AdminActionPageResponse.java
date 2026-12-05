package com.poker.holdem.admin;

import java.util.List;

/**
 * Admin actions, newest first.
 *
 * @param nextBefore pass as {@code before} for the next (older) page; null when there are no more
 */
public record AdminActionPageResponse(List<AdminActionResponse> actions, Long nextBefore) {
}
