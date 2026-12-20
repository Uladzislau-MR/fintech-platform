package com.innowise.paymentservice;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mongodb.MongoDBContainer;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Shared infrastructure for integration tests: real MongoDB and Kafka (Testcontainers) and a fake
 * random number API (WireMock), so the payment result is deterministic.
 * Started once per JVM and shared by all test classes.
 */
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final MongoDBContainer MONGO = new MongoDBContainer("mongo:8.0");

    @ServiceConnection
    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.2.2");

    protected static final WireMockServer RANDOM_API = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        MONGO.start();
        KAFKA.start();
        RANDOM_API.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("random-api.url", RANDOM_API::baseUrl);
        registry.add("random-api.timeout", () -> "2s");
    }
}
