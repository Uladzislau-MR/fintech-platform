package com.innowise.authservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Registration data: credentials for authservice plus the profile that is created in userservice.
 * The role is not accepted from the client: every self-registered account is USER.
 */
public record RegisterRequest(
        @NotBlank
        @Size(min = 3, max = 50)
        String username,

        // BCrypt only uses the first 72 bytes of a password
        @NotBlank
        @Size(min = 8, max = 72)
        String password,

        @NotBlank
        String name,

        @NotBlank
        String surname,

        @NotNull
        @Past
        LocalDate birthDate,

        @NotBlank
        @Email
        String email
) {
}
