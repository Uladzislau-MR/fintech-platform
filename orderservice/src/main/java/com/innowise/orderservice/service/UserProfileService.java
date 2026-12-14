package com.innowise.orderservice.service;

import com.innowise.orderservice.client.UserProfile;
import com.innowise.orderservice.client.UserServiceClient;
import com.innowise.orderservice.exception.UserServiceUnavailableException;
import com.innowise.orderservice.security.CurrentUser;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.function.Supplier;

import static com.innowise.orderservice.config.CacheNames.USER_PROFILES;

/**
 * Loads user profiles from userservice through a circuit breaker and caches them in Redis.
 * A failed call throws UserServiceUnavailableException, which is never cached, so the next
 * request tries again (or gets the fallback right away while the circuit is open).
 */
@Service
public class UserProfileService {

    private final UserServiceClient userServiceClient;
    private final CircuitBreaker circuitBreaker;

    public UserProfileService(UserServiceClient userServiceClient, CircuitBreaker userServiceCircuitBreaker) {
        this.userServiceClient = userServiceClient;
        this.circuitBreaker = userServiceCircuitBreaker;
    }

    @Cacheable(cacheNames = USER_PROFILES, key = "#userId")
    public UserProfile getUserProfile(Long userId) {
        Supplier<UserProfile> call = callFor(userId);
        try {
            UserProfile profile = circuitBreaker.executeSupplier(call);
            if (profile == null) {
                throw new UserServiceUnavailableException("User service returned no profile for user " + userId, null);
            }
            return profile;
        } catch (UserServiceUnavailableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new UserServiceUnavailableException("User info temporarily unavailable for user " + userId, ex);
        }
    }

    /**
     * userservice lets ADMIN read any user by id; a USER may only read himself via /api/users/me.
     * The caller's token is forwarded, so userservice enforces the same rules.
     */
    private Supplier<UserProfile> callFor(Long userId) {
        Authentication authentication = CurrentUser.authentication();
        Jwt jwt = CurrentUser.jwt();
        String token = jwt.getTokenValue();
        if (CurrentUser.isAdmin(authentication)) {
            return () -> userServiceClient.getUserById(userId, token);
        }
        if (Objects.equals(CurrentUser.id(jwt), userId)) {
            return () -> userServiceClient.getCurrentUser(token);
        }
        throw new AccessDeniedException("Cannot load the profile of another user");
    }
}
