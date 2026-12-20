package com.innowise.orderservice.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;

/**
 * Synchronous calls to userservice. The caller's own JWT is forwarded, so userservice applies
 * its usual rules: ADMIN may read any user, USER only himself (/api/users/me).
 */
@Component
public class UserServiceClient {

    private final WebClient webClient;
    private final Duration timeout;

    public UserServiceClient(WebClient userServiceWebClient, @Value("${userservice.timeout}") Duration timeout) {
        this.webClient = userServiceWebClient;
        this.timeout = timeout;
    }

    public UserProfile getUserById(Long userId, String bearerToken) {
        return webClient.get()
                .uri("/api/users/{id}", userId)
                .headers(headers -> headers.setBearerAuth(bearerToken))
                .retrieve()
                .bodyToMono(UserProfile.class)
                .block(timeout);
    }

    public UserProfile getCurrentUser(String bearerToken) {
        return webClient.get()
                .uri("/api/users/me")
                .headers(headers -> headers.setBearerAuth(bearerToken))
                .retrieve()
                .bodyToMono(UserProfile.class)
                .block(timeout);
    }
}
