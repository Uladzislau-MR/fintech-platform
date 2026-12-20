package com.innowise.orderservice.controller;

import com.github.tomakehurst.wiremock.client.WireMock;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The call to userservice: Redis cache misses and hits, and the circuit breaker fallback.
 */
class UserServiceIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void cacheMissCallsUserServiceAndCacheHitDoesNot() throws Exception {
        long orderId = orderCreatedWithEmptyCache();
        stubCurrentUser(USER_ID);

        // miss: the profile is fetched from userservice with the caller's token
        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(USER_ID))
                .andExpect(jsonPath("$.userInfoAvailable").value(true));
        USER_SERVICE.verify(exactly(1), getRequestedFor(urlEqualTo("/api/users/me"))
                .withHeader("Authorization", equalTo("Bearer token-" + USER_ID)));

        // hit: same data, no new request to userservice
        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("user7@example.com"));
        USER_SERVICE.verify(exactly(1), getRequestedFor(urlEqualTo("/api/users/me")));
    }

    @Test
    void adminLoadsOwnerProfileById() throws Exception {
        long orderId = orderCreatedWithEmptyCache();
        stubUserById(USER_ID);

        mockMvc.perform(get("/api/orders/{id}", orderId).with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(USER_ID));

        USER_SERVICE.verify(exactly(1), getRequestedFor(urlEqualTo("/api/users/" + USER_ID))
                .withHeader("Authorization", equalTo("Bearer token-" + ADMIN_ID)));
    }

    @Test
    void userServiceErrorReturnsOrderWithFallbackFlag() throws Exception {
        long orderId = orderCreatedWithEmptyCache();
        stubCurrentUserFailure();

        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId))
                .andExpect(jsonPath("$.items[0].name").value("Laptop"))
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.userInfoAvailable").value(false));
    }

    @Test
    void circuitOpensAfterRepeatedFailuresAndStopsCallingUserService() throws Exception {
        long orderId = orderCreatedWithEmptyCache();
        stubCurrentUserFailure();

        for (int i = 0; i < 8; i++) {
            mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userInfoAvailable").value(false));
        }

        assertThat(userServiceCircuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        // minimum-number-of-calls is 5: after 5 failures the circuit opens and the other 3 requests skip the network
        USER_SERVICE.verify(exactly(5), getRequestedFor(urlEqualTo("/api/users/me")));
    }

    @Test
    void failedLookupIsNotCachedSoNextRequestRetries() throws Exception {
        long orderId = orderCreatedWithEmptyCache();
        stubCurrentUserFailure();
        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(jsonPath("$.userInfoAvailable").value(false));

        USER_SERVICE.resetAll();
        stubCurrentUser(USER_ID);

        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(jsonPath("$.userInfoAvailable").value(true))
                .andExpect(jsonPath("$.user.id").value(USER_ID));
    }

    /**
     * Creates an order, then forgets everything about userservice, so each test starts with an empty cache.
     */
    private long orderCreatedWithEmptyCache() throws Exception {
        stubCurrentUser(USER_ID);
        long orderId = createOrder(USER_ID, createItem("Laptop", "1000.00"), 1);
        resetUserServiceState();
        return orderId;
    }

    private static void stubCurrentUserFailure() {
        USER_SERVICE.stubFor(WireMock.get(urlEqualTo("/api/users/me")).willReturn(aResponse().withStatus(500)));
    }
}
