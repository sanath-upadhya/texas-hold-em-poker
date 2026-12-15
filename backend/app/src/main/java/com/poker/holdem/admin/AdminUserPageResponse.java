package com.poker.holdem.admin;

import java.util.List;

/** One page of admin search results; {@code page} counts from 0. */
public record AdminUserPageResponse(List<AdminUserSummaryResponse> users, int page, int pageSize, long total) {
}
