package com.innowise.orderservice.service;

import com.innowise.orderservice.client.UserProfile;
import com.innowise.orderservice.client.UserServiceClient;
import com.innowise.orderservice.exception.UserServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTest {

    private static final long USER_ID = 7L;
    private static final UserProfile PROFILE =
            new UserProfile(USER_ID, "Shura", "Balaganov", LocalDate.of(1990, 5, 15), "shura@example.com", true);

    @Mock
    private UserServiceClient userServiceClient;

    private CircuitBreaker circuitBreaker;
    private UserProfileService userProfileService;

    @BeforeEach
    void setUp() {
        circuitBreaker = CircuitBreaker.of("test", CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofMinutes(1))
                .recordException(ex -> !(ex instanceof WebClientResponseException response
                        && response.getStatusCode().is4xxClientError()))
                .build());
        userProfileService = new UserProfileService(userServiceClient, circuitBreaker);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminLoadsAnyUserById() {
        authenticate("ADMIN", null);
        when(userServiceClient.getUserById(USER_ID, "token")).thenReturn(PROFILE);

        assertThat(userProfileService.getUserProfile(USER_ID)).isEqualTo(PROFILE);
        verify(userServiceClient, never()).getCurrentUser(any());
    }

    @Test
    void userLoadsOwnProfileThroughMe() {
        authenticate("USER", USER_ID);
        when(userServiceClient.getCurrentUser("token")).thenReturn(PROFILE);

        assertThat(userProfileService.getUserProfile(USER_ID)).isEqualTo(PROFILE);
        verify(userServiceClient, never()).getUserById(anyLong(), any());
    }

    @Test
    void userCannotLoadAnotherUsersProfile() {
        authenticate("USER", 99L);

        assertThatThrownBy(() -> userProfileService.getUserProfile(USER_ID))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void failureIsReportedAsUnavailable() {
        authenticate("ADMIN", null);
        when(userServiceClient.getUserById(USER_ID, "token")).thenThrow(serverError());

        assertThatThrownBy(() -> userProfileService.getUserProfile(USER_ID))
                .isInstanceOf(UserServiceUnavailableException.class);
    }

    @Test
    void emptyResponseIsReportedAsUnavailable() {
        authenticate("ADMIN", null);
        when(userServiceClient.getUserById(USER_ID, "token")).thenReturn(null);

        assertThatThrownBy(() -> userProfileService.getUserProfile(USER_ID))
                .isInstanceOf(UserServiceUnavailableException.class);
    }

    @Test
    void openCircuitStopsCallingUserService() {
        authenticate("ADMIN", null);
        when(userServiceClient.getUserById(USER_ID, "token")).thenThrow(serverError());

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> userProfileService.getUserProfile(USER_ID))
                    .isInstanceOf(UserServiceUnavailableException.class);
        }

        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        // two calls opened the circuit, the other three were rejected without a network call
        verify(userServiceClient, times(2)).getUserById(USER_ID, "token");
    }

    @Test
    void clientErrorsDoNotOpenTheCircuit() {
        authenticate("ADMIN", null);
        when(userServiceClient.getUserById(USER_ID, "token")).thenThrow(notFound());

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> userProfileService.getUserProfile(USER_ID))
                    .isInstanceOf(UserServiceUnavailableException.class);
        }

        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        verify(userServiceClient, times(5)).getUserById(USER_ID, "token");
    }

    private static void authenticate(String role, Long userId) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("someone")
                .claim("role", role);
        if (userId != null) {
            builder.claim("user_id", userId);
        }
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(
                builder.build(), List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static WebClientResponseException serverError() {
        return WebClientResponseException.create(HttpStatus.INTERNAL_SERVER_ERROR.value(), "boom",
                HttpHeaders.EMPTY, null, null);
    }

    private static WebClientResponseException notFound() {
        return WebClientResponseException.create(HttpStatus.NOT_FOUND.value(), "missing",
                HttpHeaders.EMPTY, null, null);
    }
}
