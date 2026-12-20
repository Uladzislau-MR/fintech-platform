package com.innowise.authservice.dto;

/**
 * Tokens returned by login and refresh. expiresIn is the access token lifetime in seconds.
 */
public record TokenResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn
) {

    public static final String TOKEN_TYPE_BEARER = "Bearer";

    public static TokenResponse ofBearer(String accessToken, String refreshToken, long expiresIn) {
        return new TokenResponse(accessToken, refreshToken, TOKEN_TYPE_BEARER, expiresIn);
    }
}
