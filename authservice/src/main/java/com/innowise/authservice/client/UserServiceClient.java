package com.innowise.authservice.client;

import com.innowise.authservice.exception.UserServiceException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Synchronous HTTP calls to userservice.
 */
@Component
public class UserServiceClient {

    private static final String USERS_PATH = "/api/users";

    private final RestClient restClient;

    public UserServiceClient(RestClient userServiceRestClient) {
        this.restClient = userServiceRestClient;
    }

    /**
     * Creates a user profile and returns its id.
     */
    public Long createUser(CreateUserRequest request) {
        try {
            UserProfileResponse response = restClient.post()
                    .uri(USERS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(UserProfileResponse.class);
            if (response == null || response.id() == null) {
                throw new UserServiceException("User service returned no user id", null, null);
            }
            return response.id();
        } catch (RestClientResponseException ex) {
            throw new UserServiceException(
                    "User service rejected the request: " + ex.getStatusCode(), ex.getStatusCode(), ex);
        } catch (ResourceAccessException ex) {
            throw new UserServiceException("User service is unavailable", null, ex);
        }
    }

    /**
     * Deletes a user profile (compensation for a failed registration).
     */
    public void deleteUser(Long userId) {
        try {
            restClient.delete()
                    .uri(USERS_PATH + "/{id}", userId)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw new UserServiceException(
                    "User service failed to delete user " + userId + ": " + ex.getStatusCode(), ex.getStatusCode(), ex);
        } catch (ResourceAccessException ex) {
            throw new UserServiceException("User service is unavailable", null, ex);
        }
    }
}
