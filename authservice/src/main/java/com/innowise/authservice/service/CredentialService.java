package com.innowise.authservice.service;

import com.innowise.authservice.dto.RegisterRequest;
import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.entity.Role;
import com.innowise.authservice.mapper.CredentialMapper;
import com.innowise.authservice.repository.CredentialRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local credential storage. Kept in its own bean so that the transaction commits
 * (and fails, if it has to) before control returns to the registration flow,
 * which then can run the compensation.
 */
@Service
@RequiredArgsConstructor
public class CredentialService {

    private final CredentialRepository credentialRepository;
    private final CredentialMapper credentialMapper;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public Credential createCredential(RegisterRequest request, Long userId) {
        Credential credential = credentialMapper.toEntity(request);
        credential.setUserId(userId);
        credential.setPasswordHash(passwordEncoder.encode(request.password()));
        credential.setRole(Role.USER);
        return credentialRepository.saveAndFlush(credential);
    }
}
