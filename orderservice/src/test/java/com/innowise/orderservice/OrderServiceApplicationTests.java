package com.innowise.orderservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class OrderServiceApplicationTests extends AbstractIntegrationTest {

    @Test
    void contextLoads() {
        // Fails if the context cannot start, e.g. when the entities and the Liquibase schema disagree
    }
}
