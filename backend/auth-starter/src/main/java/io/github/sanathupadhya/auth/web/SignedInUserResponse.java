package io.github.sanathupadhya.auth.web;

/** Who signed in. */
public record SignedInUserResponse(String id, String username) {
}
