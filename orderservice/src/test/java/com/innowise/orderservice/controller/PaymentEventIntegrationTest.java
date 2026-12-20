package com.innowise.orderservice.controller;

import com.innowise.orderservice.entity.OrderStatus;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Saga step on the order side: a PAYMENT_COMPLETED event in Kafka changes the order status.
 * Events are sent as plain JSON strings without type headers, exactly like paymentservice does.
 */
class PaymentEventIntegrationTest extends AbstractApiIntegrationTest {

    @Value("${payment.events-topic}")
    private String topic;

    private KafkaProducer<String, String> producer;

    @BeforeEach
    void createProducer() {
        producer = new KafkaProducer<>(Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()),
                new StringSerializer(), new StringSerializer());
    }

    @AfterEach
    void closeProducer() {
        producer.close();
    }

    @Test
    void successfulPaymentMarksOrderPaid() throws Exception {
        long orderId = createOrderOf(USER_ID);   // 2 x 25.50 = 51.00

        send(orderId, USER_ID, "SUCCESS", "51.00");

        awaitStatus(orderId, OrderStatus.PAID);
    }

    @Test
    void failedPaymentMarksOrderPaymentFailedAndRetryCanPayIt() throws Exception {
        long orderId = createOrderOf(USER_ID);

        send(orderId, USER_ID, "FAILED", "51.00");
        awaitStatus(orderId, OrderStatus.PAYMENT_FAILED);

        send(orderId, USER_ID, "SUCCESS", "51.00");
        awaitStatus(orderId, OrderStatus.PAID);
    }

    @Test
    void minimalEventWithOnlyOrderIdAndStatusIsProcessed() throws Exception {
        long orderId = createOrderOf(USER_ID);

        producer.send(new ProducerRecord<>(topic, "test",
                "{\"orderId\": %d, \"status\": \"SUCCESS\"}".formatted(orderId))).get();

        awaitStatus(orderId, OrderStatus.PAID);
    }

    @Test
    void paymentOfAnotherUserDoesNotChangeOrder() throws Exception {
        long orderId = createOrderOf(USER_ID);
        long markerOrderId = createOrderOf(USER_ID);

        send(orderId, OTHER_USER_ID, "SUCCESS", "51.00");
        // events of one partition are handled in order: once the marker is processed, the first one was too
        send(markerOrderId, USER_ID, "SUCCESS", "51.00");
        awaitStatus(markerOrderId, OrderStatus.PAID);

        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.CREATED);
    }

    @Test
    void brokenMessageIsSkippedAndNextOneIsProcessed() throws Exception {
        long orderId = createOrderOf(USER_ID);

        producer.send(new ProducerRecord<>(topic, String.valueOf(orderId), "{not json")).get();
        send(orderId, USER_ID, "SUCCESS", "51.00");

        awaitStatus(orderId, OrderStatus.PAID);
    }

    private long createOrderOf(long userId) throws Exception {
        stubCurrentUser(userId);
        long itemId = createItem("Mouse", "25.50");
        return createOrder(userId, itemId, 2);
    }

    /**
     * All test events use the same key, so they land in one partition and are handled in the order sent.
     */
    private void send(long orderId, long userId, String status, String amount) throws Exception {
        String json = """
                {"eventType": "PAYMENT_COMPLETED", "paymentId": "p-%d", "orderId": %d, "userId": %d,
                 "status": "%s", "paymentAmount": %s, "timestamp": "2026-12-17T12:00:00Z"}
                """.formatted(orderId, orderId, userId, status, amount);
        producer.send(new ProducerRecord<>(topic, "test", json)).get();
    }

    private void awaitStatus(long orderId, OrderStatus expected) {
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(expected));
    }
}
