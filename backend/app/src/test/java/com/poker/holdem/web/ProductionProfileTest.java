package com.poker.holdem.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.support.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * With the prod profile (docker-compose.prod.yml), Swagger UI and the API description are off.
 * The context is closed afterwards so its database connections don't count against the shared
 * test Postgres' limit while the other test classes run.
 */
@ActiveProfiles("prod")
@DirtiesContext
class ProductionProfileTest extends ApiTestBase {

    @Autowired MockMvc mvc;

    @Test
    void swaggerAndApiDescriptionAreNotServed() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().isNotFound());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound());
    }

    @Test
    void theApiStillWorks() throws Exception {
        mvc.perform(get("/api/tables/speeds")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
