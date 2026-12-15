package com.poker.holdem.user.dto;

import jakarta.validation.constraints.NotBlank;

/** The current password, to confirm that the account owner is deleting it. */
public record DeleteAccountRequest(@NotBlank String password) {

    @Override
    public String toString() {
        return "DeleteAccountRequest[password=***]";
    }
}
