package com.poker.holdem.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The game's own exceptions as RFC 9457 {@code application/problem+json} responses. Validation,
 * conflicts, 404s, 429s, Spring MVC's exceptions and the catch-all 500 (with the request id) come
 * from web-basics-starter's {@code ProblemDetailsAdvice}, which runs after this one; sign-in, sign-up
 * and reset errors from auth-starter's {@code AuthProblemsAdvice}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler {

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
}
