package com.poker.holdem.auth.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ResendCodeRequest(@NotNull UUID registrationId) {
}
