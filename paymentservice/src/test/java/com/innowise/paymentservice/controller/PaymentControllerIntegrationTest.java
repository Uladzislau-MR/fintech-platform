package com.innowise.paymentservice.controller;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.document.PaymentStatus;
import com.jayway.jsonpath.JsonPath;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentControllerIntegrationTest extends AbstractApiIntegrationTest {

    private static final Instant JAN_10 = Instant.parse("2026-01-10T10:00:00Z");
    private static final Instant FEB_10 = Instant.parse("2026-02-10T10:00:00Z");
    private static final Instant MAR_10 = Instant.parse("2026-03-10T10:00:00Z");

    @Value("${payment.events-topic}")
    private String topic;

    private KafkaConsumer<String, String> eventConsumer;

    @BeforeEach
    void subscribeToEvents() {
        eventConsumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"),
                new StringDeserializer(), new StringDeserializer());
        eventConsumer.subscribe(List.of(topic));
    }

    @AfterEach
    void closeConsumer() {
        eventConsumer.close();
    }

    // ===== POST /api/payments: async processing + Kafka event =====

    @Test
    void evenNumberMakesPaymentSuccessfulAndPublishesEvent() throws Exception {
        stubRandomNumber(42);

        String body = mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(101, "49.90")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.userId").value(USER_ID))
                .andExpect(jsonPath("$.orderId").value(101))
                .andReturn().getResponse().getContentAsString();
        String paymentId = JsonPath.read(body, "$.id");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(paymentRepository.findById(paymentId).orElseThrow().getStatus())
                        .isEqualTo(PaymentStatus.SUCCESS));

        String event = awaitEventFor(101).value();
        assertThat((String) JsonPath.read(event, "$.eventType")).isEqualTo("PAYMENT_COMPLETED");
        assertThat((String) JsonPath.read(event, "$.paymentId")).isEqualTo(paymentId);
        assertThat(((Number) JsonPath.read(event, "$.orderId")).longValue()).isEqualTo(101L);
        assertThat(((Number) JsonPath.read(event, "$.userId")).longValue()).isEqualTo(USER_ID);
        assertThat((String) JsonPath.read(event, "$.status")).isEqualTo("SUCCESS");
        assertThat(new BigDecimal(JsonPath.read(event, "$.paymentAmount").toString())).isEqualByComparingTo("49.90");
    }

    @Test
    void oddNumberMakesPaymentFailed() throws Exception {
        stubRandomNumber(7);

        String paymentId = createPayment(USER_ID, 102, "10.00");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(paymentRepository.findById(paymentId).orElseThrow().getStatus())
                        .isEqualTo(PaymentStatus.FAILED));
        assertThat((String) JsonPath.read(awaitEventFor(102).value(), "$.status")).isEqualTo("FAILED");
    }

    @Test
    void unavailableGatewayMakesPaymentFailed() throws Exception {
        RANDOM_API.stubFor(WireMock.get(urlPathEqualTo("/integers/")).willReturn(aResponse().withStatus(503)));

        String paymentId = createPayment(USER_ID, 103, "10.00");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(paymentRepository.findById(paymentId).orElseThrow().getStatus())
                        .isEqualTo(PaymentStatus.FAILED));
    }

    @Test
    void secondPaymentForSameOrderIsRejectedWhileFirstIsActive() throws Exception {
        savePayment(USER_ID, 104, PaymentStatus.SUCCESS, "10.00", JAN_10);

        mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(104, "10.00")))
                .andExpect(status().isConflict());
    }

    @Test
    void newPaymentIsAllowedAfterFailedOne() throws Exception {
        stubRandomNumber(2);
        savePayment(USER_ID, 105, PaymentStatus.FAILED, "10.00", JAN_10);

        mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(105, "10.00")))
                .andExpect(status().isAccepted());
    }

    @Test
    void invalidPaymentIsRejected() throws Exception {
        mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(106, "-5")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentAmount\": 5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(106, "1.999")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void userIdInBodyIsIgnored() throws Exception {
        stubRandomNumber(2);

        mockMvc.perform(post("/api/payments").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": 107, \"paymentAmount\": 5, \"userId\": " + OTHER_USER_ID + "}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.userId").value(USER_ID));
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(108, "5")))
                .andExpect(status().isUnauthorized());
    }

    // ===== GET /api/payments/{id} =====

    @Test
    void ownerAndAdminCanReadPaymentOthersCannot() throws Exception {
        Payment payment = savePayment(USER_ID, 200, PaymentStatus.SUCCESS, "10.00", JAN_10);

        mockMvc.perform(get("/api/payments/" + payment.getId()).with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(200));
        mockMvc.perform(get("/api/payments/" + payment.getId()).with(adminJwt()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/payments/" + payment.getId()).with(userJwt(OTHER_USER_ID)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownPaymentReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/payments/000000000000000000000000").with(adminJwt()))
                .andExpect(status().isNotFound());
    }

    // ===== GET /api/payments with filters =====

    @Test
    void userAlwaysSeesOnlyOwnPaymentsEvenWithForeignUserIdFilter() throws Exception {
        savePayment(USER_ID, 300, PaymentStatus.SUCCESS, "10.00", JAN_10);
        savePayment(OTHER_USER_ID, 301, PaymentStatus.SUCCESS, "20.00", JAN_10);

        mockMvc.perform(get("/api/payments").param("userId", String.valueOf(OTHER_USER_ID)).with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].userId").value(USER_ID));
    }

    @Test
    void adminCanFilterByUserOrderAndStatus() throws Exception {
        savePayment(USER_ID, 310, PaymentStatus.SUCCESS, "10.00", JAN_10);
        savePayment(USER_ID, 311, PaymentStatus.FAILED, "10.00", FEB_10);
        savePayment(OTHER_USER_ID, 312, PaymentStatus.SUCCESS, "20.00", MAR_10);

        mockMvc.perform(get("/api/payments").with(adminJwt()))
                .andExpect(jsonPath("$.content", hasSize(3)))
                // newest first
                .andExpect(jsonPath("$.content[0].orderId").value(312));
        mockMvc.perform(get("/api/payments").param("userId", String.valueOf(USER_ID)).with(adminJwt()))
                .andExpect(jsonPath("$.content[*].orderId", containsInAnyOrder(310, 311)));
        mockMvc.perform(get("/api/payments").param("status", "SUCCESS").with(adminJwt()))
                .andExpect(jsonPath("$.content[*].orderId", containsInAnyOrder(310, 312)));
        mockMvc.perform(get("/api/payments").param("orderId", "311").param("status", "FAILED").with(adminJwt()))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void unknownStatusFilterIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/payments").param("status", "PAID").with(adminJwt()))
                .andExpect(status().isBadRequest());
    }

    // ===== summaries (MongoDB aggregation) =====

    @Test
    void userSummaryCountsOnlyOwnSuccessfulPaymentsInRange() throws Exception {
        savePayment(USER_ID, 400, PaymentStatus.SUCCESS, "10.10", JAN_10);
        savePayment(USER_ID, 401, PaymentStatus.SUCCESS, "20.20", FEB_10);
        savePayment(USER_ID, 402, PaymentStatus.FAILED, "100.00", FEB_10);
        savePayment(USER_ID, 403, PaymentStatus.SUCCESS, "30.30", MAR_10);
        savePayment(OTHER_USER_ID, 404, PaymentStatus.SUCCESS, "1000.00", FEB_10);

        mockMvc.perform(get("/api/payments/users/" + USER_ID + "/summary")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-03-01T00:00:00Z")
                        .with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER_ID))
                .andExpect(jsonPath("$.totalAmount").value(30.30));

        // without dates: whole history
        mockMvc.perform(get("/api/payments/users/" + USER_ID + "/summary").with(userJwt(USER_ID)))
                .andExpect(jsonPath("$.totalAmount").value(60.60));
    }

    @Test
    void userCannotSeeForeignSummaryButAdminCan() throws Exception {
        savePayment(OTHER_USER_ID, 410, PaymentStatus.SUCCESS, "15.00", JAN_10);

        mockMvc.perform(get("/api/payments/users/" + OTHER_USER_ID + "/summary").with(userJwt(USER_ID)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/payments/users/" + OTHER_USER_ID + "/summary").with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(15.00));
    }

    @Test
    void summaryWithoutPaymentsIsZero() throws Exception {
        mockMvc.perform(get("/api/payments/users/" + USER_ID + "/summary").with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(0));
    }

    @Test
    void platformSummaryIsForAdminOnly() throws Exception {
        savePayment(USER_ID, 420, PaymentStatus.SUCCESS, "10.00", JAN_10);
        savePayment(OTHER_USER_ID, 421, PaymentStatus.SUCCESS, "5.50", FEB_10);
        savePayment(OTHER_USER_ID, 422, PaymentStatus.PENDING, "99.00", FEB_10);

        mockMvc.perform(get("/api/payments/summary").with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.totalAmount").value(15.50));
        mockMvc.perform(get("/api/payments/summary").param("from", "2026-02-01T00:00:00Z").with(adminJwt()))
                .andExpect(jsonPath("$.totalAmount").value(5.50));
        mockMvc.perform(get("/api/payments/summary").with(userJwt(USER_ID)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidDateRangeIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/payments/summary")
                        .param("from", "2026-03-01T00:00:00Z")
                        .param("to", "2026-01-01T00:00:00Z")
                        .with(adminJwt()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/payments/summary").param("from", "yesterday").with(adminJwt()))
                .andExpect(status().isBadRequest());
    }

    // ===== helpers =====

    private String createPayment(long userId, long orderId, String amount) throws Exception {
        String body = mockMvc.perform(post("/api/payments").with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(orderId, amount)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private static String paymentJson(long orderId, String amount) {
        return """
                {"orderId": %d, "paymentAmount": %s}
                """.formatted(orderId, amount);
    }

    /**
     * Reads the topic until the event of the given order arrives (the key is the order id).
     */
    private ConsumerRecord<String, String> awaitEventFor(long orderId) {
        ConsumerRecord<String, String>[] found = new ConsumerRecord[1];
        await().atMost(Duration.ofSeconds(15)).until(() -> {
            for (ConsumerRecord<String, String> consumed : eventConsumer.poll(Duration.ofMillis(500))) {
                if (String.valueOf(orderId).equals(consumed.key())) {
                    found[0] = consumed;
                }
            }
            return found[0] != null;
        });
        return found[0];
    }
}
