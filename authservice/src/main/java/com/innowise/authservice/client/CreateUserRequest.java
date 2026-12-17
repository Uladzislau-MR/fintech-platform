package com.innowise.authservice.client;

import java.time.LocalDate;

/**
 * Body of POST /api/users in userservice.
 */
public record CreateUserRequest(
        String name,
        String surname,
        LocalDate birthDate,
        String email
) {
}
