package com.innowise.authservice.service;

import com.innowise.authservice.client.CreateUserRequest;
import com.innowise.authservice.client.UserServiceClient;
import com.innowise.authservice.dto.LoginRequest;
import com.innowise.authservice.dto.RegisterRequest;
import com.innowise.authservice.dto.RegisterResponse;
import com.innowise.authservice.dto.TokenResponse;
import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.entity.Role;
import com.innowise.authservice.exception.InvalidTokenException;
import com.innowise.authservice.exception.UserServiceException;
import com.innowise.authservice.exception.UsernameAlreadyExistsException;
import com.innowise.authservice.mapper.CredentialMapper;
import com.innowise.authservice.repository.CredentialRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final long USER_ID = 42L;

    @Mock
    private CredentialRepository credentialRepository;
    @Mock
    private CredentialService credentialService;
    @Mock
    private UserServiceClient userServiceClient;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;

    private final CredentialMapper credentialMapper = Mappers.getMapper(CredentialMapper.class);

    private AuthService authService;
    private RegisterRequest registerRequest;
    private Credential credential;

    @BeforeEach
    void setUp() {
        authService = new AuthService(credentialRepository, credentialService, userServiceClient,
                credentialMapper, passwordEncoder, jwtService);
        registerRequest = new RegisterRequest("shura", "secret123", "Shura", "Balaganov",
                LocalDate.of(1990, 5, 15), "shura@example.com");
        credential = new Credential();
        credential.setId(1L);
        credential.setUserId(USER_ID);
        credential.setUsername("shura");
        credential.setPasswordHash("hash");
        credential.setRole(Role.USER);
    }

    // ---------- register ----------

    @Test
    void registerCreatesProfileThenSavesCredentials() {
        when(credentialRepository.existsByUsername("shura")).thenReturn(false);
        when(userServiceClient.createUser(any(CreateUserRequest.class))).thenReturn(USER_ID);
        when(credentialService.createCredential(registerRequest, USER_ID)).thenReturn(credential);

        RegisterResponse response = authService.register(registerRequest);

        assertThat(response.userId()).isEqualTo(USER_ID);
        assertThat(response.username()).isEqualTo("shura");
        assertThat(response.role()).isEqualTo(Role.USER);
        verify(userServiceClient).createUser(new CreateUserRequest("Shura", "Balaganov",
                LocalDate.of(1990, 5, 15), "shura@example.com"));
        verify(userServiceClient, never()).deleteUser(anyLong());
    }

    @Test
    void registerWithTakenUsernameFailsBeforeCallingUserService() {
        when(credentialRepository.existsByUsername("shura")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest))
                .isInstanceOf(UsernameAlreadyExistsException.class);
        verify(userServiceClient, never()).createUser(any());
        verify(credentialService, never()).createCredential(any(), any());
    }

    @Test
    void registerDeletesProfileWhenLocalSaveFails() {
        DataIntegrityViolationException saveError = new DataIntegrityViolationException("duplicate");
        when(credentialRepository.existsByUsername("shura")).thenReturn(false);
        when(userServiceClient.createUser(any())).thenReturn(USER_ID);
        when(credentialService.createCredential(registerRequest, USER_ID)).thenThrow(saveError);

        assertThatThrownBy(() -> authService.register(registerRequest)).isSameAs(saveError);
        verify(userServiceClient).deleteUser(USER_ID);
    }

    @Test
    void registerKeepsOriginalErrorWhenCompensationFails() {
        DataIntegrityViolationException saveError = new DataIntegrityViolationException("duplicate");
        UserServiceException deleteError = new UserServiceException("down", null, null);
        when(credentialRepository.existsByUsername("shura")).thenReturn(false);
        when(userServiceClient.createUser(any())).thenReturn(USER_ID);
        when(credentialService.createCredential(registerRequest, USER_ID)).thenThrow(saveError);
        doThrow(deleteError).when(userServiceClient).deleteUser(USER_ID);

        assertThatThrownBy(() -> authService.register(registerRequest))
                .isSameAs(saveError)
                .hasSuppressedException(deleteError);
    }

    @Test
    void registerDoesNotSaveCredentialsWhenUserServiceFails() {
        when(credentialRepository.existsByUsername("shura")).thenReturn(false);
        when(userServiceClient.createUser(any()))
                .thenThrow(new UserServiceException("conflict", HttpStatus.CONFLICT, null));

        assertThatThrownBy(() -> authService.register(registerRequest))
                .isInstanceOf(UserServiceException.class);
        verify(credentialService, never()).createCredential(any(), any());
        verify(userServiceClient, never()).deleteUser(anyLong());
    }

    // ---------- login ----------

    @Test
    void loginReturnsAccessAndRefreshTokens() {
        when(credentialRepository.findByUsername("shura")).thenReturn(Optional.of(credential));
        when(passwordEncoder.matches("secret123", "hash")).thenReturn(true);
        when(jwtService.generateAccessToken(credential)).thenReturn("access");
        when(jwtService.generateRefreshToken(credential)).thenReturn("refresh");
        when(jwtService.getAccessTokenTtlSeconds()).thenReturn(900L);

        TokenResponse response = authService.login(new LoginRequest("shura", "secret123"));

        assertThat(response.accessToken()).isEqualTo("access");
        assertThat(response.refreshToken()).isEqualTo("refresh");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900L);
    }

    @Test
    void loginWithWrongPasswordFails() {
        when(credentialRepository.findByUsername("shura")).thenReturn(Optional.of(credential));
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("shura", "wrong")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid username or password");
        verify(jwtService, never()).generateAccessToken(any());
    }

    @Test
    void loginWithUnknownUserFailsWithSameMessage() {
        when(credentialRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("ghost", "secret123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid username or password");
    }

    // ---------- refresh ----------

    @Test
    void refreshIssuesNewAccessTokenAndKeepsRefreshToken() {
        when(jwtService.validateRefreshToken("refresh")).thenReturn(refreshJwt("shura", USER_ID));
        when(credentialRepository.findByUsername("shura")).thenReturn(Optional.of(credential));
        when(jwtService.generateAccessToken(credential)).thenReturn("new-access");
        when(jwtService.getAccessTokenTtlSeconds()).thenReturn(900L);

        TokenResponse response = authService.refresh("refresh");

        assertThat(response.accessToken()).isEqualTo("new-access");
        assertThat(response.refreshToken()).isEqualTo("refresh");
    }

    @Test
    void refreshFailsWhenAccountWasDeleted() {
        when(jwtService.validateRefreshToken("refresh")).thenReturn(refreshJwt("shura", USER_ID));
        when(credentialRepository.findByUsername("shura")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh("refresh")).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void refreshFailsWhenUsernameBelongsToAnotherUser() {
        when(jwtService.validateRefreshToken("refresh")).thenReturn(refreshJwt("shura", 7L));
        when(credentialRepository.findByUsername("shura")).thenReturn(Optional.of(credential));

        assertThatThrownBy(() -> authService.refresh("refresh")).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void refreshPropagatesInvalidTokenFromJwtService() {
        when(jwtService.validateRefreshToken("access"))
                .thenThrow(new InvalidTokenException("Token is not a refresh token"));

        assertThatThrownBy(() -> authService.refresh("access")).isInstanceOf(InvalidTokenException.class);
        verify(credentialRepository, never()).findByUsername(any());
    }

    private static Jwt refreshJwt(String username, long userId) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("refresh")
                .header("alg", "RS256")
                .subject(username)
                .claim(JwtService.CLAIM_USER_ID, userId)
                .claim(JwtService.CLAIM_TYPE, JwtService.TYPE_REFRESH)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
    }
}
