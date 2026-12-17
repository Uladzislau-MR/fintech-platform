package com.innowise.orderservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * User data received from userservice and embedded into order responses. Serializable because it is cached in Redis.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserProfile(
        Long id,
        String name,
        String surname,
        LocalDate birthDate,
        String email,
        Boolean active
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
