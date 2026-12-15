package com.poker.holdem.chat.api;

import com.poker.holdem.persistence.entity.Avatar;

/** A player found by username, with whether you muted them. */
public record MuteSearchResultResponse(String username, Avatar avatar, boolean muted) {
}
