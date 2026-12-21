package com.innowise.apigateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

/**
 * Edge security: every request except login / register / refresh must carry a valid JWT from authservice.
 * Invalid requests are rejected here with 401 and never reach the internal network.
 * The downstream services validate the same token again (Zero Trust: the gateway is not trusted blindly).
 * The Authorization header is forwarded to them unchanged by the gateway.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_AUTH_ENDPOINTS = {
            "/api/auth/login",
            "/api/auth/register",
            // the client has no valid access token at this point, only a refresh token in the body
            "/api/auth/refresh"
    };

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                // stateless: no session, the token is checked on every request
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.POST, PUBLIC_AUTH_ENDPOINTS).permitAll()
                        // Kubernetes probes call these without a token
                        .pathMatchers(HttpMethod.GET, "/actuator/health/**").permitAll()
                        .anyExchange().authenticated())
                // Bearer token -> signature, expiry checked with the public keys from authservice JWKS.
                // Missing or invalid token -> 401 with WWW-Authenticate: Bearer
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }
}
