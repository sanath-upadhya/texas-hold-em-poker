package io.github.sanathupadhya.webbasics;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Names the user behind a request for the request log ({@code user=...}). The app provides one as a
 * bean, for example from its Spring Security authentication; without one every line says {@code -}.
 */
@FunctionalInterface
public interface RequestUserResolver {

    /** The user's name, or null when nobody is signed in. */
    String currentUser(HttpServletRequest request);
}
