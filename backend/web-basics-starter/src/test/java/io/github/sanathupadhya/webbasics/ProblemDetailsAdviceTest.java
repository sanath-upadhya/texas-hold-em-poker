package io.github.sanathupadhya.webbasics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;

class ProblemDetailsAdviceTest {

    private final ProblemDetailsAdvice handler = new ProblemDetailsAdvice();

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
    void notAllowedIsA409WithTheMessage() {
        ProblemDetail body = handler.notAllowed(new NotAllowedException("You have the most friends allowed (200)"));

        assertThat(body.getStatus()).isEqualTo(409);
        assertThat(body.getDetail()).isEqualTo("You have the most friends allowed (200)");
        assertThat(body.getProperties()).isNullOrEmpty();
    }

    @Test
    void securityExceptionsAreLeftToSpringSecurity() {
        AccessDeniedException denied = new AccessDeniedException("no");

        assertThatThrownBy(() -> handler.unexpected(denied)).isSameAs(denied);
    }
}
