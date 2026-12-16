package com.poker.holdem.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.support.ApiTestBase;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** app.login-limit: 10 failures per account, 30 per address, in 15 minutes. */
class LoginLimitApiTest extends ApiTestBase {

    private static final String IP = "203.0.113.7";

    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void createAccount() {
        auth.createAccount(new io.github.sanathupadhya.auth.NewAccount("alice", "alice@example.com",
                passwordEncoder.encode("correct-horse"), java.util.Map.of()));
    }

    @Test
    void tenFailuresForAnAccountStopEvenTheRightPasswordUntilTheWindowEnds() throws Exception {
        for (int i = 0; i < 10; i++) {
            login("alice", "wrong-password", IP).andExpect(status().isUnauthorized());
        }

        login("alice", "correct-horse", IP)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(900))
                .andExpect(jsonPath("$.detail").value("Too many failed sign-in attempts. Try again in 15 minutes."));

        clock.advance(Duration.ofMinutes(14));
        login("alice", "correct-horse", IP)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.retryAfterSeconds").value(60))
                .andExpect(jsonPath("$.detail").value("Too many failed sign-in attempts. Try again in 1 minute."));

        clock.advance(Duration.ofMinutes(1));
        login("alice", "correct-horse", IP).andExpect(status().isOk());
    }

    @Test
    void theAccountCountsTheSameByUsernameAndEmailAndFromAnyAddress() throws Exception {
        for (int i = 0; i < 5; i++) {
            login("ALICE", "wrong-password", "198.51.100." + i).andExpect(status().isUnauthorized());
            login("alice@example.com", "wrong-password", "198.51.100." + (i + 10))
                    .andExpect(status().isUnauthorized());
        }

        login("alice", "correct-horse", "192.0.2.1").andExpect(status().isTooManyRequests());
    }

    @Test
    void anUnknownNameIsLimitedTheSameWay() throws Exception {
        for (int i = 0; i < 10; i++) {
            login("nobody", "wrong-password", IP).andExpect(status().isUnauthorized());
        }

        login("nobody", "wrong-password", IP).andExpect(status().isTooManyRequests());
        login("alice", "correct-horse", IP).andExpect(status().isOk());
    }

    @Test
    void aCorrectPasswordClearsTheAccountsCount() throws Exception {
        for (int i = 0; i < 9; i++) {
            login("alice", "wrong-password", IP).andExpect(status().isUnauthorized());
        }
        login("alice", "correct-horse", IP).andExpect(status().isOk());

        for (int i = 0; i < 9; i++) {
            login("alice", "wrong-password", IP).andExpect(status().isUnauthorized());
        }
        login("alice", "correct-horse", IP).andExpect(status().isOk());
    }

    @Test
    void thirtyFailuresFromOneAddressStopItForEveryAccount() throws Exception {
        for (int i = 0; i < 30; i++) {
            login("guess" + i, "wrong-password", IP).andExpect(status().isUnauthorized());
        }

        login("alice", "correct-horse", IP).andExpect(status().isTooManyRequests());
        login("alice", "correct-horse", "192.0.2.1").andExpect(status().isOk());
    }

    private ResultActions login(String login, String password, String ip) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .content("""
                        {"login": "%s", "password": "%s", "acceptTerms": true}""".formatted(login, password)));
    }
}
