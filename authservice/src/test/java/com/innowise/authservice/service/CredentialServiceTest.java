package com.innowise.authservice.service;

import com.innowise.authservice.dto.RegisterRequest;
import com.innowise.authservice.entity.Credential;
import com.innowise.authservice.entity.Role;
import com.innowise.authservice.mapper.CredentialMapper;
import com.innowise.authservice.repository.CredentialRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CredentialServiceTest {

    @Mock
    private CredentialRepository credentialRepository;

    private final CredentialMapper credentialMapper = Mappers.getMapper(CredentialMapper.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private CredentialService credentialService;

    @BeforeEach
    void setUp() {
        credentialService = new CredentialService(credentialRepository, credentialMapper, passwordEncoder);
    }

    @Test
    void createCredentialHashesPasswordAndAssignsUserRole() {
        when(credentialRepository.saveAndFlush(any(Credential.class))).thenAnswer(inv -> inv.getArgument(0));
        RegisterRequest request = new RegisterRequest("shura", "secret123", "Shura", "Balaganov",
                LocalDate.of(1990, 5, 15), "shura@example.com");

        Credential saved = credentialService.createCredential(request, 42L);

        assertThat(saved.getUsername()).isEqualTo("shura");
        assertThat(saved.getUserId()).isEqualTo(42L);
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.getPasswordHash()).isNotEqualTo("secret123");
        assertThat(passwordEncoder.matches("secret123", saved.getPasswordHash())).isTrue();
        assertThat(saved.getId()).isNull();
    }
}
