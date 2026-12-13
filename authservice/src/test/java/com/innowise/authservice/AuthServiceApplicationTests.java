package com.innowise.authservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class AuthServiceApplicationTests extends AbstractIntegrationTest {

    @Test
    void contextLoads() {
        // Fails if the context cannot start, e.g. when the entity and the Liquibase schema disagree
    }
}
