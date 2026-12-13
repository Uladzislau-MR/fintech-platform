package com.innowise.userservice.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads the id of the caller from the validated JWT. The id never comes from the request
 * path or body, so a user cannot act on somebody else's data (BOLA / IDOR protection).
 */
public final class CurrentUser {

    public static final String USER_ID_CLAIM = "user_id";

    private CurrentUser() {
    }

    public static Long id(Jwt jwt) {
        Object userId = jwt == null ? null : jwt.getClaim(USER_ID_CLAIM);
        if (userId instanceof Number number) {
            return number.longValue();
        }
        throw new AccessDeniedException("Token does not contain a user id");
    }
}
