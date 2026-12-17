package com.innowise.authservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Part of the userservice response we need: the id of the created profile (our user_id).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserProfileResponse(
        Long id
) {
}
