package com.poker.holdem.admin;

import jakarta.validation.constraints.Size;

/** Deploy latest, with an optional note for the activity log. */
public record DeployRequest(@Size(max = 200) String note) {}
