package com.innowise.userservice.controller;

import org.junit.jupiter.api.Test;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kubernetes calls the probe endpoints without a token.
 * anonymous() overrides the default admin token of AbstractApiIntegrationTest.
 */
class HealthProbesIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void livenessAndReadinessAreUpWithoutToken() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness").with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness").with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void otherActuatorEndpointsAreNotPublished() throws Exception {
        mockMvc.perform(get("/actuator/env").with(anonymous()))
                .andExpect(status().isUnauthorized());
    }
}
