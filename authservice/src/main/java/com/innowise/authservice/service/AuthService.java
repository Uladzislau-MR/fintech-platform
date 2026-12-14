package com.innowise.authservice.service;

import com.innowise.authservice.client.UserServiceClient;
import com.innowise.authservice.dto.LoginRequest;
import com.innowise.authservice.dto.RegisterRequest;
import com.innowise.authservice.dto.RegisterResponse;
import com.innowise.authservice.dto.TokenResponse;
import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.exception.InvalidTokenException;
import com.innowise.authservice.exception.UsernameAlreadyExistsException;
import com.innowise.authservice.mapper.CredentialMapper;
import com.innowise.authservice.repository.CredentialRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String BAD_CREDENTIALS = "Invalid username or password";

    private final CredentialRepository credentialRepository;
    private final CredentialService credentialService;
    private final UserServiceClient userServiceClient;
    private final CredentialMapper credentialMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    /**
     * Creates the profile in userservice, then stores credentials locally.
     * If the local save fails, the profile is deleted again (compensating transaction).
     * Not transactional itself: no database transaction is held open during the HTTP call.
     */
    public RegisterResponse register(RegisterRequest request) {
        if (credentialRepository.existsByUsername(request.username())) {
            throw new UsernameAlreadyExistsException(request.username());
        }

        Long userId = userServiceClient.createUser(credentialMapper.toCreateUserRequest(request));

        try {
            Credential saved = credentialService.createCredential(request, userId);
            return credentialMapper.toResponse(saved);
        } catch (RuntimeException ex) {
            compensate(userId, ex);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        Credential credential = credentialRepository.findByUsername(request.username())
                .orElseThrow(() -> new BadCredentialsException(BAD_CREDENTIALS));
        if (!passwordEncoder.matches(request.password(), credential.getPasswordHash())) {
            throw new BadCredentialsException(BAD_CREDENTIALS);
        }
        return issueTokens(credential, jwtService.generateRefreshToken(credential));
    }

    /**
     * Issues a new access token for a valid refresh token. The role is read from the
     * database again, so a changed role or a deleted account takes effect.
     */
    @Transactional(readOnly = true)
    public TokenResponse refresh(String refreshToken) {
        Jwt jwt = jwtService.validateRefreshToken(refreshToken);
        Credential credential = credentialRepository.findByUsername(jwt.getSubject())
                .filter(found -> Objects.equals(found.getUserId(), userIdOf(jwt)))
                .orElseThrow(() -> new InvalidTokenException("Account for this token no longer exists"));
        return issueTokens(credential, refreshToken);
    }

    private TokenResponse issueTokens(Credential credential, String refreshToken) {
        return TokenResponse.ofBearer(
                jwtService.generateAccessToken(credential),
                refreshToken,
                jwtService.getAccessTokenTtlSeconds());
    }

    private static Long userIdOf(Jwt jwt) {
        Object userId = jwt.getClaim(JwtService.CLAIM_USER_ID);
        return userId instanceof Number number ? number.longValue() : null;
    }

    private void compensate(Long userId, RuntimeException cause) {
        log.warn("Saving credentials failed, deleting user {} in userservice", userId, cause);
        try {
            userServiceClient.deleteUser(userId);
        } catch (RuntimeException compensationError) {
            // Keep the original error for the client; the ghost profile must be cleaned up manually
            log.error("Compensation failed: user {} was not deleted in userservice", userId, compensationError);
            cause.addSuppressed(compensationError);
        }
    }
}
