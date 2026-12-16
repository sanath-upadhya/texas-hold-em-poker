package io.github.sanathupadhya.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.security.Principal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The starter in a small app, the way another project would use it: login, then a signed-in call. */
@SpringBootTest(classes = AuthWebTest.App.class, properties = {
        "auth.jwt-secret=test-only-secret-that-is-at-least-32-bytes",
        "auth.issuer=test",
        "auth.login-limit.account-failures=2"})
@AutoConfigureMockMvc
class AuthWebTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    static class App {

        @Bean
        TestAccounts testAccounts() {
            return new TestAccounts();
        }

        @Bean
        SecurityFilterChain api(HttpSecurity http, AccountJwtConverter accounts) throws Exception {
            return http.csrf(c -> c.disable())
                    .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                    .authorizeHttpRequests(a -> a
                            .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                            .requestMatchers("/error").permitAll()
                            .requestMatchers("/admin").hasRole("ADMIN")
                            .anyRequest().authenticated())
                    .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(accounts)))
                    .build();
        }

        @RestController
        static class Me {
            @GetMapping("/me")
            Map<String, String> me(Principal principal) {
                return Map.of("id", principal.getName());
            }

            @GetMapping("/admin")
            Map<String, String> admin() {
                return Map.of("ok", "yes");
            }
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TestAccounts accounts;

    @Test
    void logsInAndUsesTheToken() throws Exception {
        String body = mvc.perform(login("alice", "correct-horse"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(14400))
                .andExpect(jsonPath("$.user.id").value("a1"))
                .andExpect(jsonPath("$.user.username").value("alice"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.accessToken");

        mvc.perform(get("/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("a1"));
        // Roles come from AuthAccounts on every request.
        mvc.perform(get("/admin").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        // A locked account's token stops working at once.
        accounts.lock("a1");
        mvc.perform(get("/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void failuresAreProblemDetails() throws Exception {
        accounts.add("b1", "bob", "bob@example.com", "bobs-password", false);
        mvc.perform(login("bob", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid username or password"));
        mvc.perform(login("bob", "wrong")).andExpect(status().isUnauthorized());
        mvc.perform(login("bob", "bobs-password"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber());

        accounts.add("c1", "carol", "carol@example.com", "carols-password", true);
        mvc.perform(login("carol", "carols-password"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Account locked"))
                .andExpect(jsonPath("$.detail").value("This account is locked."));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"login\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/me").header("Authorization", "Bearer not-a-token")).andExpect(status().isUnauthorized());
    }

    private static org.springframework.test.web.servlet.RequestBuilder login(String login, String password) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(login, password));
    }
}
