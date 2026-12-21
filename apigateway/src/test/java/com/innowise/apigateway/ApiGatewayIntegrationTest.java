package com.innowise.apigateway;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.util.Date;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.innowise.apigateway.filter.CorrelationIdFilter.CORRELATION_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Full flow through the real gateway on Netty: security filter chain -> route -> downstream service.
 * authservice, userservice, orderservice and paymentservice are replaced by WireMock; the fake authservice also serves the JWKS
 * with the public key of a test RSA key pair, so tokens are validated exactly as in production.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiGatewayIntegrationTest {

    private static final WireMockServer AUTH_SERVICE = startWireMock();
    private static final WireMockServer USER_SERVICE = startWireMock();
    private static final WireMockServer ORDER_SERVICE = startWireMock();
    private static final WireMockServer PAYMENT_SERVICE = startWireMock();

    private static final RSAKey SIGNING_KEY = generateRsaKey();
    private static final RSAKey FOREIGN_KEY = generateRsaKey();

    @LocalServerPort
    private int port;

    private WebTestClient client;

    @DynamicPropertySource
    static void downstreamServices(DynamicPropertyRegistry registry) {
        registry.add("AUTH_SERVICE_URL", AUTH_SERVICE::baseUrl);
        registry.add("USER_SERVICE_URL", USER_SERVICE::baseUrl);
        registry.add("ORDER_SERVICE_URL", ORDER_SERVICE::baseUrl);
        registry.add("PAYMENT_SERVICE_URL", PAYMENT_SERVICE::baseUrl);
        registry.add("AUTH_JWKS_URI", () -> AUTH_SERVICE.baseUrl() + "/.well-known/jwks.json");
    }

    @AfterAll
    static void stopWireMock() {
        AUTH_SERVICE.stop();
        USER_SERVICE.stop();
        ORDER_SERVICE.stop();
        PAYMENT_SERVICE.stop();
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
        for (WireMockServer server : new WireMockServer[]{AUTH_SERVICE, USER_SERVICE, ORDER_SERVICE, PAYMENT_SERVICE}) {
            server.resetAll();
            server.stubFor(any(anyUrl()).willReturn(aResponse().withStatus(200).withBody("ok")));
        }
        // JWKS of the fake authservice: only the public part of the signing key
        AUTH_SERVICE.stubFor(get(urlEqualTo("/.well-known/jwks.json")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody(new JWKSet(SIGNING_KEY.toPublicJWK()).toString())));
    }

    // ===== public auth endpoints =====

    @Test
    void loginIsPublicAndRoutedToAuthService() {
        client.post().uri("/api/auth/login").bodyValue("{}").exchange()
                .expectStatus().isOk();

        AUTH_SERVICE.verify(postRequestedFor(urlEqualTo("/api/auth/login")));
    }

    @Test
    void registerIsPublicAndRoutedToAuthService() {
        client.post().uri("/api/auth/register").bodyValue("{}").exchange()
                .expectStatus().isOk();

        AUTH_SERVICE.verify(postRequestedFor(urlEqualTo("/api/auth/register")));
    }

    @Test
    void refreshIsPublicAndRoutedToAuthService() {
        client.post().uri("/api/auth/refresh").bodyValue("{}").exchange()
                .expectStatus().isOk();

        AUTH_SERVICE.verify(postRequestedFor(urlEqualTo("/api/auth/refresh")));
    }

    // ===== Kubernetes probes =====

    @Test
    void healthProbesAreUpWithoutToken() {
        client.get().uri("/actuator/health/liveness").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
        client.get().uri("/actuator/health/readiness").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void otherActuatorEndpointsAreNotPublic() {
        client.get().uri("/actuator/env").exchange()
                .expectStatus().isUnauthorized();
    }

    // ===== rejected at the edge =====

    @Test
    void requestWithoutTokenIsRejectedAndNeverReachesService() {
        client.get().uri("/api/users/me").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueMatches(HttpHeaders.WWW_AUTHENTICATE, "Bearer.*");

        assertThat(USER_SERVICE.findAll(anyRequestedFor(anyUrl()))).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        Instant past = Instant.now().minusSeconds(3600);
        String token = sign(SIGNING_KEY, past, past.plusSeconds(600));

        client.get().uri("/api/orders").headers(h -> h.setBearerAuth(token)).exchange()
                .expectStatus().isUnauthorized();

        assertThat(ORDER_SERVICE.findAll(anyRequestedFor(anyUrl()))).isEmpty();
    }

    @Test
    void tokenSignedWithForeignKeyIsRejected() {
        String token = sign(FOREIGN_KEY, Instant.now(), Instant.now().plusSeconds(600));

        client.get().uri("/api/users/me").headers(h -> h.setBearerAuth(token)).exchange()
                .expectStatus().isUnauthorized();

        assertThat(USER_SERVICE.findAll(anyRequestedFor(anyUrl()))).isEmpty();
    }

    @Test
    void malformedTokenIsRejected() {
        client.get().uri("/api/items").headers(h -> h.setBearerAuth("not-a-jwt")).exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void otherAuthEndpointsAreNotPublic() {
        client.get().uri("/api/auth/login").exchange()
                .expectStatus().isUnauthorized();

        assertThat(AUTH_SERVICE.findAll(anyRequestedFor(urlPathEqualTo("/api/auth/login")))).isEmpty();
    }

    // ===== routing with a valid token =====

    @Test
    void usersAreRoutedToUserServiceWithAuthorizationHeader() {
        String token = validToken();

        client.get().uri("/api/users/me").headers(h -> h.setBearerAuth(token)).exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo("ok");

        // the token is forwarded, so userservice can validate it again (defense in depth)
        USER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/users/me"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer " + token)));
    }

    @Test
    void usersRootPathIsRoutedToUserService() {
        client.get().uri("/api/users?page=0").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isOk();

        USER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/users?page=0")));
    }

    @Test
    void cardsAreRoutedToUserService() {
        client.get().uri("/api/cards/5").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isOk();

        USER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/cards/5")));
    }

    @Test
    void ordersAreRoutedToOrderService() {
        client.get().uri("/api/orders/10").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isOk();

        ORDER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/orders/10")));
        assertThat(USER_SERVICE.findAll(anyRequestedFor(anyUrl()))).isEmpty();
    }

    @Test
    void itemsAreRoutedToOrderService() {
        client.get().uri("/api/items").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isOk();

        ORDER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/items")));
    }

    @Test
    void paymentsAreRoutedToPaymentService() {
        client.get().uri("/api/payments/users/7/summary").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isOk();

        PAYMENT_SERVICE.verify(getRequestedFor(urlEqualTo("/api/payments/users/7/summary")));
        assertThat(ORDER_SERVICE.findAll(anyRequestedFor(anyUrl()))).isEmpty();
    }

    @Test
    void paymentsWithoutTokenAreRejected() {
        client.post().uri("/api/payments").bodyValue("{}").exchange()
                .expectStatus().isUnauthorized();

        assertThat(PAYMENT_SERVICE.findAll(anyRequestedFor(anyUrl()))).isEmpty();
    }

    @Test
    void unknownPathReturnsNotFound() {
        client.get().uri("/api/unknown").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void downstreamErrorStatusIsPassedThrough() {
        ORDER_SERVICE.stubFor(get(urlEqualTo("/api/orders/404")).willReturn(aResponse().withStatus(404)));

        client.get().uri("/api/orders/404").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isNotFound();
    }

    // ===== correlation id =====

    @Test
    void correlationIdIsGeneratedWhenMissing() {
        client.get().uri("/api/items").headers(h -> h.setBearerAuth(validToken())).exchange()
                .expectStatus().isOk()
                .expectHeader().valueMatches(CORRELATION_ID_HEADER, "[0-9a-f-]{36}");

        ORDER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/items"))
                .withHeader(CORRELATION_ID_HEADER, matching("[0-9a-f-]{36}")));
    }

    @Test
    void clientCorrelationIdIsKept() {
        client.get().uri("/api/items")
                .headers(h -> {
                    h.setBearerAuth(validToken());
                    h.set(CORRELATION_ID_HEADER, "abc-123");
                })
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(CORRELATION_ID_HEADER, "abc-123");

        ORDER_SERVICE.verify(getRequestedFor(urlEqualTo("/api/items"))
                .withHeader(CORRELATION_ID_HEADER, equalTo("abc-123")));
    }

    @Test
    void invalidClientCorrelationIdIsReplaced() {
        client.get().uri("/api/items")
                .headers(h -> {
                    h.setBearerAuth(validToken());
                    h.set(CORRELATION_ID_HEADER, "<script>");
                })
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueMatches(CORRELATION_ID_HEADER, "[0-9a-f-]{36}");
    }

    // ===== helpers =====

    private static String validToken() {
        return sign(SIGNING_KEY, Instant.now(), Instant.now().plusSeconds(600));
    }

    private static String sign(RSAKey key, Instant issuedAt, Instant expiresAt) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("7")
                .claim("role", "USER")
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        try {
            jwt.sign(new RSASSASigner(key));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    private static RSAKey generateRsaKey() {
        try {
            return new RSAKeyGenerator(2048).keyUse(KeyUse.SIGNATURE).keyIDFromThumbprint(true).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static WireMockServer startWireMock() {
        WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        return server;
    }
}
