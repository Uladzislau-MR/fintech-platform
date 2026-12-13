package com.innowise.authservice.service;

import com.innowise.authservice.config.JwtKeyConfig;
import com.innowise.authservice.controller.JwksController;
import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.entity.Role;
import com.innowise.authservice.exception.InvalidTokenException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final Duration ACCESS_TTL = Duration.ofMinutes(15);
    private static final Duration REFRESH_TTL = Duration.ofDays(7);

    private final JwtKeyConfig keyConfig = new JwtKeyConfig();

    private RSAKey rsaKey;
    private JwtDecoder jwtDecoder;
    private JwtService jwtService;
    private Credential credential;

    @BeforeEach
    void setUp() throws Exception {
        rsaKey = keyConfig.rsaKey();
        jwtDecoder = keyConfig.jwtDecoder(rsaKey);
        jwtService = newService(Clock.systemUTC(), ACCESS_TTL, REFRESH_TTL);

        credential = new Credential();
        credential.setUserId(42L);
        credential.setUsername("shura");
        credential.setRole(Role.USER);
    }

    @Test
    void accessTokenContainsUserIdRoleTypeAndExpiry() {
        Jwt jwt = jwtDecoder.decode(jwtService.generateAccessToken(credential));

        assertThat(jwt.getSubject()).isEqualTo("shura");
        assertThat(jwt.<Number>getClaim(JwtService.CLAIM_USER_ID).longValue()).isEqualTo(42L);
        assertThat(jwt.getClaimAsString(JwtService.CLAIM_ROLE)).isEqualTo("USER");
        assertThat(jwt.getClaimAsString(JwtService.CLAIM_TYPE)).isEqualTo(JwtService.TYPE_ACCESS);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(ACCESS_TTL);
    }

    @Test
    void refreshTokenHasRefreshTypeAndLongerLifetime() {
        Jwt jwt = jwtDecoder.decode(jwtService.generateRefreshToken(credential));

        assertThat(jwt.getClaimAsString(JwtService.CLAIM_TYPE)).isEqualTo(JwtService.TYPE_REFRESH);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(REFRESH_TTL);
    }

    @Test
    void tokenIsSignedWithRs256AndCarriesKeyId() throws Exception {
        SignedJWT signed = SignedJWT.parse(jwtService.generateAccessToken(credential));

        assertThat(signed.getHeader().getAlgorithm().getName()).isEqualTo("RS256");
        assertThat(signed.getHeader().getKeyID()).isEqualTo(rsaKey.getKeyID());
    }

    @Test
    void tokenIsVerifiedWithPublicKeyFromJwks() throws Exception {
        String token = jwtService.generateAccessToken(credential);
        Map<String, Object> jwksJson = new JwksController(rsaKey).jwks().getBody();

        JWKSet jwks = JWKSet.parse(jwksJson);
        RSAKey publicKey = (RSAKey) jwks.getKeyByKeyId(rsaKey.getKeyID());
        Jwt jwt = NimbusJwtDecoder.withPublicKey(publicKey.toRSAPublicKey()).build().decode(token);

        assertThat(publicKey.isPrivate()).isFalse();
        assertThat(jwt.getSubject()).isEqualTo("shura");
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtService.generateAccessToken(credential);
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace("\"USER\"", "\"ADMIN\"");
        String forged = parts[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + "." + parts[2];

        assertThatThrownBy(() -> jwtDecoder.decode(forged)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() throws Exception {
        RSAKey otherKey = keyConfig.rsaKey();
        JwtService otherService = new JwtService(keyConfig.jwtEncoder(otherKey), keyConfig.jwtDecoder(otherKey),
                otherKey, ACCESS_TTL, REFRESH_TTL, Clock.systemUTC());
        String foreignToken = otherService.generateAccessToken(credential);

        assertThatThrownBy(() -> jwtDecoder.decode(foreignToken)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String expired = newService(twoHoursAgo, ACCESS_TTL, REFRESH_TTL).generateAccessToken(credential);

        assertThatThrownBy(() -> jwtDecoder.decode(expired)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void validateRefreshTokenAcceptsRefreshToken() {
        Jwt jwt = jwtService.validateRefreshToken(jwtService.generateRefreshToken(credential));

        assertThat(jwt.getSubject()).isEqualTo("shura");
    }

    @Test
    void validateRefreshTokenRejectsAccessToken() {
        String accessToken = jwtService.generateAccessToken(credential);

        assertThatThrownBy(() -> jwtService.validateRefreshToken(accessToken))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void validateRefreshTokenRejectsExpiredRefreshToken() {
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String expired = newService(twoHoursAgo, ACCESS_TTL, Duration.ofMinutes(30)).generateRefreshToken(credential);

        assertThatThrownBy(() -> jwtService.validateRefreshToken(expired))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void serviceTokenIsShortLivedAdminTokenWithoutUserId() {
        Jwt jwt = jwtDecoder.decode(jwtService.generateServiceToken());

        assertThat(jwt.getSubject()).isEqualTo(JwtService.SERVICE_SUBJECT);
        assertThat(jwt.getClaimAsString(JwtService.CLAIM_ROLE)).isEqualTo("ADMIN");
        assertThat(jwt.getClaimAsString(JwtService.CLAIM_TYPE)).isEqualTo(JwtService.TYPE_ACCESS);
        assertThat(jwt.hasClaim(JwtService.CLAIM_USER_ID)).isFalse();
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void accessTokenTtlIsReportedInSeconds() {
        assertThat(jwtService.getAccessTokenTtlSeconds()).isEqualTo(900L);
    }

    private JwtService newService(Clock clock, Duration accessTtl, Duration refreshTtl) {
        return new JwtService(keyConfig.jwtEncoder(rsaKey), jwtDecoder, rsaKey, accessTtl, refreshTtl, clock);
    }
}
