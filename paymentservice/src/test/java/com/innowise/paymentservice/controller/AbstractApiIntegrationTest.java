package com.innowise.paymentservice.controller;

import com.innowise.paymentservice.AbstractIntegrationTest;
import com.innowise.paymentservice.config.SecurityConfig;
import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.document.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentRepository;
import com.innowise.paymentservice.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.Instant;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

/**
 * Full flow: HTTP -> security filters -> controller -> service -> MongoDB, Kafka and the fake random API.
 */
@SpringBootTest
abstract class AbstractApiIntegrationTest extends AbstractIntegrationTest {

    protected static final long ADMIN_ID = 1L;
    protected static final long USER_ID = 7L;
    protected static final long OTHER_USER_ID = 8L;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    protected PaymentRepository paymentRepository;

    protected MockMvc mockMvc;

    @BeforeEach
    void setUpApi() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        RANDOM_API.resetAll();
        // deleteAll, not drop: the collection with its validator and indexes stays
        paymentRepository.deleteAll();
    }

    protected static JwtRequestPostProcessor adminJwt() {
        return tokenFor(ADMIN_ID, "ADMIN");
    }

    protected static JwtRequestPostProcessor userJwt(long userId) {
        return tokenFor(userId, "USER");
    }

    private static JwtRequestPostProcessor tokenFor(long userId, String role) {
        return jwt()
                .jwt(token -> token.tokenValue("token-" + userId)
                        .subject("user" + userId)
                        .claim(SecurityConfig.ROLE_CLAIM, role)
                        .claim(CurrentUser.USER_ID_CLAIM, userId))
                .authorities(SecurityConfig.roleAuthoritiesConverter());
    }

    protected static void stubRandomNumber(int number) {
        RANDOM_API.stubFor(get(urlPathEqualTo("/integers/"))
                .willReturn(aResponse().withStatus(200).withBody(number + "\n")));
    }

    /**
     * Inserts a payment directly, bypassing the API (for filter and summary tests).
     */
    protected Payment savePayment(long userId, long orderId, PaymentStatus status, String amount, Instant timestamp) {
        Payment payment = new Payment();
        payment.setUserId(userId);
        payment.setOrderId(orderId);
        payment.setStatus(status);
        payment.setPaymentAmount(new BigDecimal(amount));
        payment.setTimestamp(timestamp);
        return paymentRepository.save(payment);
    }
}
