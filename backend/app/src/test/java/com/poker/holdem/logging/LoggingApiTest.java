package com.poker.holdem.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.poker.holdem.support.ApiTestBase;
import io.github.sanathupadhya.webbasics.RequestLoggingFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@ExtendWith(OutputCaptureExtension.class)
class LoggingApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;

    @Test
    void signUpAndLoginsAreLoggedWithoutSecrets(CapturedOutput output) throws Exception {
        ResultActions started = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username": "logan", "email": "logan@example.com", "password": "secret-horse-1", "acceptTerms": true}"""))
                .andExpect(status().isAccepted());
        String id = JsonPath.read(started.andReturn().getResponse().getContentAsString(), "$.registrationId");
        String code = emails.lastCodeFor("logan@example.com");
        mvc.perform(post("/api/auth/register/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"registrationId": "%s", "code": "%s"}""".formatted(id, code)))
                .andExpect(status().isCreated());

        String token = JsonPath.read(login("logan", "secret-horse-1").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        login("logan", "wrong-horse").andExpect(status().isUnauthorized());
        login("nobody@example.com", "whatever").andExpect(status().isUnauthorized());

        assertThat(output.getOut())
                .contains("Sign-up started: user=logan email=l***@example.com registration=" + id)
                .contains("Account created: user=logan")
                .contains("Login: user=logan")
                .contains("Login failed: user=logan reason=wrong-password")
                .contains("Login failed: login=n***@example.com reason=unknown-user")
                .contains("POST /api/auth/login 200")
                .contains("GET /api/users/me 200")
                .containsPattern("GET /api/users/me 200 \\d+ms user=logan ")
                .contains("POST /api/auth/login 401")
                .doesNotContain("secret-horse-1")
                .doesNotContain("wrong-horse")
                .doesNotContain("logan@example.com")
                .doesNotContain("code=" + code);
    }

    @Test
    void requestsGetAnIdThatIsLoggedAndReturned(CapturedOutput output) throws Exception {
        String requestId = mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(RequestLoggingFilter.REQUEST_ID_HEADER))
                .andReturn().getResponse().getHeader(RequestLoggingFilter.REQUEST_ID_HEADER);

        assertThat(output.getOut()).containsPattern(
                "\\[" + requestId + "\\] .*GET /api/users/me 401 \\d+ms user=- ip=");
    }

    @Test
    void aSafeClientRequestIdIsReusedAndAnUnsafeOneReplaced(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/users/me").header(RequestLoggingFilter.REQUEST_ID_HEADER, "abc-123"))
                .andExpect(header().string(RequestLoggingFilter.REQUEST_ID_HEADER, "abc-123"));
        String replaced = mvc.perform(get("/api/users/me")
                        .header(RequestLoggingFilter.REQUEST_ID_HEADER, "forged line ${jndi:x}"))
                .andReturn().getResponse().getHeader(RequestLoggingFilter.REQUEST_ID_HEADER);

        assertThat(replaced).matches("[0-9a-f]{8}");
        assertThat(output.getOut()).doesNotContain("forged line").contains("[abc-123]");
    }

    @Test
    void healthChecksAreNotLogged(CapturedOutput output) throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());

        assertThat(output.getOut()).doesNotContain("/actuator/health");
    }

    private ResultActions login(String login, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"login": "%s", "password": "%s", "acceptTerms": true}""".formatted(login, password)));
    }
}
