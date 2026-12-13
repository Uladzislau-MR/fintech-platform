package com.innowise.authservice.service;

import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.exception.InvalidTokenException;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Issues RS256-signed access and refresh tokens and validates refresh tokens.
 */
@Service
public class JwtService {

    public static final String CLAIM_USER_ID = "user_id";
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_TYPE = "type";
    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final String keyId;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final Clock clock;

    public JwtService(JwtEncoder jwtEncoder,
                      JwtDecoder jwtDecoder,
                      RSAKey rsaKey,
                      @Value("${jwt.access-token-ttl}") Duration accessTokenTtl,
                      @Value("${jwt.refresh-token-ttl}") Duration refreshTokenTtl,
                      Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.jwtDecoder = jwtDecoder;
        this.keyId = rsaKey.getKeyID();
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
        this.clock = clock;
    }

    public String generateAccessToken(Credential credential) {
        return generateToken(credential, TYPE_ACCESS, accessTokenTtl);
    }

    public String generateRefreshToken(Credential credential) {
        return generateToken(credential, TYPE_REFRESH, refreshTokenTtl);
    }

    public long getAccessTokenTtlSeconds() {
        return accessTokenTtl.toSeconds();
    }

    /**
     * Checks signature and expiry (done by the decoder) and that the token is a refresh token.
     *
     * @throws org.springframework.security.oauth2.jwt.JwtException if the signature is wrong or the token expired
     * @throws InvalidTokenException if the token is not a refresh token
     */
    public Jwt validateRefreshToken(String token) {
        Jwt jwt = jwtDecoder.decode(token);
        if (!TYPE_REFRESH.equals(jwt.getClaimAsString(CLAIM_TYPE))) {
            throw new InvalidTokenException("Token is not a refresh token");
        }
        return jwt;
    }

    private String generateToken(Credential credential, String type, Duration ttl) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(credential.getUsername())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim(CLAIM_USER_ID, credential.getUserId())
                .claim(CLAIM_ROLE, credential.getRole().name())
                .claim(CLAIM_TYPE, type)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keyId)
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
