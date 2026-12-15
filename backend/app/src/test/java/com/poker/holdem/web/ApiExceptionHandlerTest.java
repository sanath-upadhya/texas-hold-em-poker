package com.poker.holdem.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.logging.RequestLoggingFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;

class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void unexpectedErrorsBecomeA500WithTheRequestId() throws Exception {
        MDC.put(RequestLoggingFilter.MDC_KEY, "3f9c2a1b");

        ProblemDetail body = handler.unexpected(new IllegalStateException("database exploded"));

        assertThat(body.getStatus()).isEqualTo(500);
        assertThat(body.getDetail()).doesNotContain("database exploded");
        assertThat(body.getProperties()).containsEntry("requestId", "3f9c2a1b");
    }

    @Test
    void securityExceptionsAreLeftToSpringSecurity() {
        AccessDeniedException denied = new AccessDeniedException("no");

        assertThatThrownBy(() -> handler.unexpected(denied)).isSameAs(denied);
    }
}
