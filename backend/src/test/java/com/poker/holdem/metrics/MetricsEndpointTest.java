package com.poker.holdem.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.support.ApiTestBase;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Alloy scrapes /actuator/prometheus without a token, over the Compose network only. */
class MetricsEndpointTest extends ApiTestBase {

    @Autowired MockMvc mvc;

    @Test
    void metricsArePublicAndIncludeTheAppsOwn() throws Exception {
        String metrics = scrape();

        assertThat(metrics)
                .contains("jvm_memory_used_bytes")
                .contains("hikaricp_connections_active")
                .contains("holdem_tables_running")
                .contains("holdem_practice_tables_running")
                .contains("holdem_sockets_open")
                .contains("holdem_players_seated")
                // Counters exist at 0 before anything happened.
                .contains("holdem_signups_total")
                .contains("holdem_emails_total{application=\"holdem\",kind=\"password_reset\",result=\"failed\"}")
                .contains("application=\"holdem\"");
    }

    @Test
    void loginsAreCountedByResult() throws Exception {
        double before = value(scrape(), "holdem_logins_total", "unknown_user");

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"login": "nobody-here", "password": "whatever-123"}"""))
                .andExpect(status().isUnauthorized());

        String after = scrape();
        assertThat(value(after, "holdem_logins_total", "unknown_user")).isEqualTo(before + 1);
        // Requests are timed per endpoint, with buckets for latency percentiles.
        assertThat(after).contains("http_server_requests_seconds_bucket").contains("uri=\"/api/auth/login\"");
    }

    private String scrape() throws Exception {
        return mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** The value of {@code name} for the series with {@code result="..."}, 0 if there is none yet. */
    private static double value(String metrics, String name, String result) {
        Matcher m = Pattern.compile("(?m)^" + name + "\\{[^}]*result=\"" + result + "\"[^}]*} (\\S+)$")
                .matcher(metrics);
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }
}
