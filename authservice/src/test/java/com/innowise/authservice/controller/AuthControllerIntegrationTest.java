package com.innowise.authservice.controller;

import com.innowise.authservice.AbstractIntegrationTest;
import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.entity.Role;
import com.innowise.authservice.repository.CredentialRepository;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full flow: HTTP -> security filters -> controller -> service -> PostgreSQL,
 * with userservice replaced by WireMock.
 */
@SpringBootTest
class AuthControllerIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_ID = 42L;
    private static final String PASSWORD = "secret123";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private CredentialRepository credentialRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        credentialRepository.deleteAll();
        USER_SERVICE.resetAll();
    }

    // ---------- Kubernetes probes ----------

    @Test
    void healthProbesAreUpWithoutToken() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    // ---------- register ----------

    @Test
    void registerCreatesProfileAndStoresHashedPassword() throws Exception {
        stubCreateUser(USER_ID);

        register("shura")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(USER_ID))
                .andExpect(jsonPath("$.username").value("shura"))
                .andExpect(jsonPath("$.role").value("USER"));

        Credential saved = credentialRepository.findByUsername("shura").orElseThrow();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();

        USER_SERVICE.verify(postRequestedFor(urlEqualTo("/api/users"))
                .withHeader("Authorization", matching("Bearer .+"))
                .withRequestBody(equalToJson("""
                        {"name": "Shura", "surname": "Balaganov", "birthDate": "1990-05-15", "email": "shura@example.com"}
                        """)));
    }

    @Test
    void callsToUserServiceCarryServiceTokenSignedByThisService() throws Exception {
        stubCreateUser(USER_ID);

        register("shura").andExpect(status().isCreated());

        String authorization = USER_SERVICE.findAll(postRequestedFor(urlEqualTo("/api/users")))
                .getFirst().getHeader("Authorization");
        Jwt serviceToken = decodeWithJwks(authorization.substring("Bearer ".length()));
        assertThat(serviceToken.getSubject()).isEqualTo("authservice");
        assertThat(serviceToken.getClaimAsString("role")).isEqualTo("ADMIN");
    }

    @Test
    void registerWithTakenUsernameReturns409WithoutCallingUserService() throws Exception {
        saveCredential("shura", USER_ID);

        register("shura")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.path").value("/api/auth/register"));

        USER_SERVICE.verify(exactly(0), postRequestedFor(urlEqualTo("/api/users")));
    }

    @Test
    void registerWithInvalidBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "", "password": "short", "email": "not-an-email"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"));

        USER_SERVICE.verify(exactly(0), postRequestedFor(urlEqualTo("/api/users")));
    }

    @Test
    void registerDeletesProfileWhenLocalSaveFails() throws Exception {
        // user_id 42 is already taken locally, so saving the new credentials violates the unique constraint
        saveCredential("other", USER_ID);
        stubCreateUser(USER_ID);
        USER_SERVICE.stubFor(delete(urlEqualTo("/api/users/" + USER_ID))
                .willReturn(aResponse().withStatus(204)));

        register("shura").andExpect(status().isConflict());

        USER_SERVICE.verify(exactly(1), deleteRequestedFor(urlEqualTo("/api/users/" + USER_ID))
                .withHeader("Authorization", matching("Bearer .+")));
        assertThat(credentialRepository.findByUsername("shura")).isEmpty();
    }

    @Test
    void registerPassesUserServiceConflictToClient() throws Exception {
        USER_SERVICE.stubFor(WireMock.post(urlEqualTo("/api/users")).willReturn(aResponse().withStatus(409)));

        register("shura").andExpect(status().isConflict());

        assertThat(credentialRepository.existsByUsername("shura")).isFalse();
        USER_SERVICE.verify(exactly(0), deleteRequestedFor(urlPathMatching("/api/users/.*")));
    }

    @Test
    void registerReturns502WhenUserServiceFails() throws Exception {
        USER_SERVICE.stubFor(WireMock.post(urlEqualTo("/api/users")).willReturn(aResponse().withStatus(500)));

        register("shura")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("User service is unavailable"));

        assertThat(credentialRepository.existsByUsername("shura")).isFalse();
    }

    // ---------- login ----------

    @Test
    void loginReturnsSignedTokensWithUserIdAndRole() throws Exception {
        saveCredential("shura", USER_ID);

        String body = login("shura", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();

        Jwt access = decodeWithJwks(JsonPath.read(body, "$.accessToken"));
        assertThat(access.getSubject()).isEqualTo("shura");
        assertThat(access.<Number>getClaim("user_id").longValue()).isEqualTo(USER_ID);
        assertThat(access.getClaimAsString("role")).isEqualTo("USER");
        assertThat(access.getClaimAsString("type")).isEqualTo("access");

        Jwt refresh = decodeWithJwks(JsonPath.read(body, "$.refreshToken"));
        assertThat(refresh.getClaimAsString("type")).isEqualTo("refresh");
    }

    @Test
    void loginWithWrongPasswordReturns401() throws Exception {
        saveCredential("shura", USER_ID);

        login("shura", "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void loginWithUnknownUserReturnsSame401() throws Exception {
        login("ghost", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    // ---------- refresh ----------

    @Test
    void refreshReturnsNewAccessToken() throws Exception {
        saveCredential("shura", USER_ID);
        String refreshToken = JsonPath.read(loginBody(), "$.refreshToken");

        String body = refresh(refreshToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").value(refreshToken))
                .andReturn().getResponse().getContentAsString();

        Jwt access = decodeWithJwks(JsonPath.read(body, "$.accessToken"));
        assertThat(access.getClaimAsString("type")).isEqualTo("access");
        assertThat(access.<Number>getClaim("user_id").longValue()).isEqualTo(USER_ID);
    }

    @Test
    void refreshWithAccessTokenReturns401() throws Exception {
        saveCredential("shura", USER_ID);
        String accessToken = JsonPath.read(loginBody(), "$.accessToken");

        refresh(accessToken).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshWithGarbageTokenReturns401() throws Exception {
        refresh("not.a.token")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired token"));
    }

    // ---------- JWKS and security ----------

    @Test
    void jwksExposesOnlyThePublicKeyUsedForSigning() throws Exception {
        saveCredential("shura", USER_ID);
        String accessToken = JsonPath.read(loginBody(), "$.accessToken");
        String kid = SignedJWT.parse(accessToken).getHeader().getKeyID();

        mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].kid").value(kid))
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"))
                .andExpect(jsonPath("$.keys[0].n").exists())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }

    @Test
    void protectedUrlWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/something-protected")).andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private void stubCreateUser(long id) {
        USER_SERVICE.stubFor(WireMock.post(urlEqualTo("/api/users")).willReturn(aResponse()
                .withStatus(201)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"id": %d, "name": "Shura", "surname": "Balaganov", "birthDate": "1990-05-15",
                         "email": "shura@example.com", "active": true, "cards": []}
                        """.formatted(id))));
    }

    private void saveCredential(String username, long userId) {
        Credential credential = new Credential();
        credential.setUsername(username);
        credential.setUserId(userId);
        credential.setPasswordHash(passwordEncoder.encode(PASSWORD));
        credential.setRole(Role.USER);
        credentialRepository.saveAndFlush(credential);
    }

    private ResultActions register(String username) throws Exception {
        return postJson("/api/auth/register", """
                {"username": "%s", "password": "%s", "name": "Shura", "surname": "Balaganov",
                 "birthDate": "1990-05-15", "email": "shura@example.com"}
                """.formatted(username, PASSWORD));
    }

    private ResultActions login(String username, String password) throws Exception {
        return postJson("/api/auth/login", """
                {"username": "%s", "password": "%s"}
                """.formatted(username, password));
    }

    private String loginBody() throws Exception {
        return login("shura", PASSWORD).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions refresh(String token) throws Exception {
        return postJson("/api/auth/refresh", """
                {"refreshToken": "%s"}
                """.formatted(token));
    }

    private ResultActions postJson(String url, String json) throws Exception {
        return mockMvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    /**
     * Verifies the token the way another service would: with the public key taken from the JWKS endpoint.
     */
    private Jwt decodeWithJwks(String token) throws Exception {
        String jwksJson = mockMvc.perform(get("/.well-known/jwks.json"))
                .andReturn().getResponse().getContentAsString();
        String kid = SignedJWT.parse(token).getHeader().getKeyID();
        RSAKey publicKey = (RSAKey) JWKSet.parse(jwksJson).getKeyByKeyId(kid);
        return NimbusJwtDecoder.withPublicKey(publicKey.toRSAPublicKey()).build().decode(token);
    }
}
