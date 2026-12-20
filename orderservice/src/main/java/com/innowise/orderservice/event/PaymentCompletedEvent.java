package com.innowise.orderservice.event;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * PAYMENT_COMPLETED event from paymentservice (topic payment-events), read from JSON.
 * Our own copy of the contract: the services share no code, only the JSON format.
 */
public record PaymentCompletedEvent(
        String eventType,
        String paymentId,
        Long orderId,
        Long userId,
        PaymentResult status,
        BigDecimal paymentAmount,
        Instant timestamp
) {

    public enum PaymentResult {
        SUCCESS,
        FAILED
    }
}
