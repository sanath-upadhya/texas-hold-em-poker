package io.github.sanathupadhya.friends.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Send a friend request to the player with this username (any letter case). */
public record FriendRequestRequest(@NotBlank @Size(max = 32) String username) {}
