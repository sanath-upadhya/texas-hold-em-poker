package io.github.sanathupadhya.auth.web;

import jakarta.validation.constraints.NotBlank;

/** {@code login} is either the username or the email address. */
public record LoginRequest(@NotBlank String login, @NotBlank String password) {

    @Override
    public String toString() {
        return "LoginRequest[login=" + login + ", password=***]";
    }
}
