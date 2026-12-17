package com.innowise.authservice;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Shared infrastructure for integration tests: a real PostgreSQL (Testcontainers) and a fake
 * userservice (WireMock). Both are started once per JVM and shared by all test classes,
 * so cached Spring contexts never point to a stopped container.
 */
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    protected static final WireMockServer USER_SERVICE = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        POSTGRES.start();
        USER_SERVICE.start();
    }

    @DynamicPropertySource
    static void userServiceProperties(DynamicPropertyRegistry registry) {
        registry.add("userservice.url", USER_SERVICE::baseUrl);
    }
}
