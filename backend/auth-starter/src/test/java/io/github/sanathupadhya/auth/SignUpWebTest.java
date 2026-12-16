package io.github.sanathupadhya.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.sanathupadhya.auth.mail.VerificationEmailSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The starter's sign-up and password reset endpoints, with its own users table. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = SignUpWebTest.App.class,
        properties = "auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes")
@AutoConfigureMockMvc
class SignUpWebTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class App {

        @Bean
        RecordingEmails emails() {
            return new RecordingEmails();
        }

        @Bean
        SecurityFilterChain open(HttpSecurity http) throws Exception {
            return http.csrf(c -> c.disable()).authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", TestDatabases::newDatabaseUrl);
        registry.add("spring.datasource.username", TestDatabases.POSTGRES::getUsername);
        registry.add("spring.datasource.password", TestDatabases.POSTGRES::getPassword);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private VerificationEmailSender sender;

    private ResultActions send(String path, String json) throws Exception {
        return mvc.perform(post("/api/auth" + path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String lastCode() {
        return ((RecordingEmails) sender).lastCode();
    }

    @Test
    void signUpResetAndLogIn() throws Exception {
        String registered = send("/register", """
                {"username":"grace","email":"grace@example.com","password":"password1"}""")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.email").value("g•••@example.com"))
                .andExpect(jsonPath("$.resendInSeconds").value(60))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(registered, "$.id");
        send("/register/resend", "{\"registrationId\":\"" + id + "\"}").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber());
        send("/register/verify", "{\"registrationId\":\"" + id + "\",\"code\":\"" + wrong() + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.attemptsRemaining").value(4));
        send("/register/verify", "{\"registrationId\":\"" + id + "\",\"code\":\"" + lastCode() + "\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.user.username").value("grace"));
        send("/register", """
                {"username":"grace","email":"other@example.com","password":"password1"}""")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("username"));

        String reset = send("/password-reset", "{\"email\":\"grace@example.com\"}")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String resetId = JsonPath.read(reset, "$.id");
        send("/password-reset/confirm", "{\"resetId\":\"" + resetId + "\",\"code\":\"" + lastCode()
                + "\",\"newPassword\":\"password2\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("grace"));
        send("/password-reset/confirm", "{\"resetId\":\"" + resetId + "\",\"code\":\"123456\",\"newPassword\":\"password3\"}")
                .andExpect(status().isNotFound());

        send("/login", "{\"login\":\"grace\",\"password\":\"password2\"}").andExpect(status().isOk());
    }

    private String wrong() {
        return lastCode().equals("000000") ? "111111" : "000000";
    }
}
