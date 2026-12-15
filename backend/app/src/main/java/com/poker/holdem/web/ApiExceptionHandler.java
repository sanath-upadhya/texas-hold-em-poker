package com.poker.holdem.web;

import com.poker.holdem.auth.InvalidCredentialsException;
import com.poker.holdem.auth.registration.CodeExpiredException;
import com.poker.holdem.auth.registration.EmailDeliveryException;
import com.poker.holdem.auth.registration.InvalidCodeException;
import com.poker.holdem.auth.registration.RegistrationNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The game's own exceptions as RFC 9457 {@code application/problem+json} responses. Validation,
 * conflicts, 404s, 429s, Spring MVC's exceptions and the catch-all 500 (with the request id) come
 * from web-basics-starter's {@code ProblemDetailsAdvice}, which runs after this one.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** A table move the rules don't allow right now (not your turn, seat taken, ...). */
    @ExceptionHandler(com.poker.holdem.engine.IllegalActionException.class)
    ProblemDetail illegalAction(com.poker.holdem.engine.IllegalActionException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    /** The table moved to another server mid-request; nothing was changed. */
    @ExceptionHandler(com.poker.holdem.table.LeaseLostException.class)
    ProblemDetail leaseLost(com.poker.holdem.table.LeaseLostException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        problem.setProperty("retryAfterSeconds", 5);
        return problem;
    }

    /** No server can serve the table this moment (starting up or moving). */
    @ExceptionHandler(com.poker.holdem.table.TableUnavailableException.class)
    ProblemDetail tableUnavailable(com.poker.holdem.table.TableUnavailableException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        problem.setProperty("retryAfterSeconds", 3);
        return problem;
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ProblemDetail invalidCredentials(InvalidCredentialsException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(com.poker.holdem.auth.AccountLockedException.class)
    ProblemDetail accountLocked(com.poker.holdem.auth.AccountLockedException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        body.setTitle("Account locked");
        return body;
    }

    @ExceptionHandler(InvalidCodeException.class)
    ProblemDetail invalidCode(InvalidCodeException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        body.setProperty("attemptsRemaining", ex.getAttemptsRemaining());
        return body;
    }

    @ExceptionHandler(CodeExpiredException.class)
    ProblemDetail codeExpired(CodeExpiredException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.GONE, ex.getMessage());
    }

    @ExceptionHandler(RegistrationNotFoundException.class)
    ProblemDetail registrationNotFound(RegistrationNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(com.poker.holdem.auth.reset.PasswordResetNotFoundException.class)
    ProblemDetail passwordResetNotFound(com.poker.holdem.auth.reset.PasswordResetNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(EmailDeliveryException.class)
    ProblemDetail emailDelivery(EmailDeliveryException ex) {
        log.warn("Verification email failed", ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }
}
