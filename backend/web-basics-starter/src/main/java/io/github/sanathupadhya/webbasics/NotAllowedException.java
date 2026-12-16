package io.github.sanathupadhya.webbasics;

/**
 * The request is understood but not allowed right now: a limit is reached, or it clashes with how
 * things stand (already friends, ...). Mapped to HTTP 409 with the message as {@code detail}.
 */
public class NotAllowedException extends RuntimeException {

    public NotAllowedException(String message) {
        super(message);
    }
}
