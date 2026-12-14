package com.innowise.orderservice.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;

@Configuration
public class UserServiceClientConfig {

    public static final String USER_SERVICE_CIRCUIT_BREAKER = "userService";

    @Bean
    public WebClient userServiceWebClient(WebClient.Builder builder, @Value("${userservice.url}") String baseUrl) {
        return builder.baseUrl(baseUrl).build();
    }

    /**
     * Opens after too many failed calls, then rejects calls immediately for a while instead of
     * waiting for a broken userservice. 4xx answers (e.g. 404 for a deleted user) are not failures
     * of userservice and do not count.
     */
    @Bean
    public CircuitBreaker userServiceCircuitBreaker(
            @Value("${userservice.circuit-breaker.sliding-window-size}") int slidingWindowSize,
            @Value("${userservice.circuit-breaker.minimum-number-of-calls}") int minimumNumberOfCalls,
            @Value("${userservice.circuit-breaker.failure-rate-threshold}") float failureRateThreshold,
            @Value("${userservice.circuit-breaker.wait-duration-in-open-state}") Duration waitDurationInOpenState) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(slidingWindowSize)
                .minimumNumberOfCalls(minimumNumberOfCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(waitDurationInOpenState)
                .recordException(ex -> !(ex instanceof WebClientResponseException response
                        && response.getStatusCode().is4xxClientError()))
                .build();
        return CircuitBreaker.of(USER_SERVICE_CIRCUIT_BREAKER, config);
    }
}
