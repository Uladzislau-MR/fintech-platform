package com.innowise.paymentservice.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Who is calling, read from the validated JWT. The user id never comes from the request path or body.
 */
public final class CurrentUser {

    public static final String USER_ID_CLAIM = "user_id";
    private static final String ROLE_ADMIN = "ROLE_ADMIN";

    private CurrentUser() {
    }

    public static Long id(Jwt jwt) {
        Object userId = jwt == null ? null : jwt.getClaim(USER_ID_CLAIM);
        if (userId instanceof Number number) {
            return number.longValue();
        }
        throw new AccessDeniedException("Token does not contain a user id");
    }

    public static boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
    }

    public static Authentication authentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    public static Jwt jwt() {
        Authentication authentication = authentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return jwt;
        }
        throw new AccessDeniedException("No JWT in the security context");
    }
}
