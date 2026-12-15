package com.poker.holdem.web;

import com.poker.holdem.auth.ConflictException;
import com.poker.holdem.auth.InvalidCredentialsException;
import com.poker.holdem.auth.InvalidFieldException;
import com.poker.holdem.auth.registration.CodeExpiredException;
import com.poker.holdem.auth.registration.EmailDeliveryException;
import com.poker.holdem.auth.registration.InvalidCodeException;
import com.poker.holdem.auth.registration.RegistrationNotFoundException;
import com.poker.holdem.auth.registration.TooManyRequestsException;
import com.poker.holdem.logging.RequestLoggingFilter;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns exceptions into RFC 9457 {@code application/problem+json} responses. Field-level errors
 * appear under an {@code errors} property, e.g. {@code {"errors": {"username": "size must be ..."}}}.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> errors.putIfAbsent(e.getField(), e.getDefaultMessage()));
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(InvalidFieldException.class)
    ProblemDetail invalidField(InvalidFieldException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        body.setProperty("errors", Map.of(ex.getField(), ex.getMessage()));
        return body;
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        body.setProperty("field", ex.getField());
        return body;
    }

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

    @ExceptionHandler(java.util.NoSuchElementException.class)
    ProblemDetail notFound(java.util.NoSuchElementException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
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

    @ExceptionHandler(TooManyRequestsException.class)
    ResponseEntity<ProblemDetail> tooManyRequests(TooManyRequestsException ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
        body.setProperty("retryAfterSeconds", ex.getRetryAfterSeconds());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(body);
    }

    @ExceptionHandler(EmailDeliveryException.class)
    ProblemDetail emailDelivery(EmailDeliveryException ex) {
        log.warn("Verification email failed", ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    /**
     * Anything unexpected: the stack trace goes to the log, the client gets a plain 500 with the
     * request id ({@code requestId}) so a bug report can be matched to that log entry.
     */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex) throws Exception {
        if (ex instanceof AuthenticationException || ex instanceof AccessDeniedException) {
            throw ex; // Spring Security turns these into 401/403.
        }
        log.error("Unhandled error", ex);
        ProblemDetail body = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
        String requestId = MDC.get(RequestLoggingFilter.MDC_KEY);
        if (requestId != null) {
            body.setProperty("requestId", requestId);
        }
        return body;
    }
}
