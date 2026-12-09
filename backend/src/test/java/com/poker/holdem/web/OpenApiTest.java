package com.poker.holdem.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.poker.holdem.support.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** The frontend generates its TypeScript types from this document. */
class OpenApiTest extends ApiTestBase {

    @Autowired MockMvc mvc;

    @Test
    void apiDescriptionIsPublicAndListsAuthEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/auth/register'].post").exists())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post").exists())
                .andExpect(jsonPath("$.paths['/api/users/me'].get").exists())
                .andExpect(jsonPath("$.paths['/api/users/me/avatar'].put").exists())
                .andExpect(jsonPath("$.components.schemas.Avatar.enum.length()").value(16))
                .andExpect(jsonPath("$.components.schemas.UserResponse.required.length()").value(10))
                .andExpect(jsonPath("$.components.schemas.AuthResponse.required.length()").value(4));
    }
}
