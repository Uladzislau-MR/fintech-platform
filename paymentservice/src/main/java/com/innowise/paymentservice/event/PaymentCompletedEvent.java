package com.innowise.paymentservice.event;

import com.innowise.paymentservice.document.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Published to the payment-events topic when a payment got its final status (SUCCESS or FAILED).
 * orderservice consumes it and marks the order PAID or PAYMENT_FAILED.
 * userId and amount let orderservice check that the payment really matches the order.
 */
public record PaymentCompletedEvent(
        String eventType,
        String paymentId,
        Long orderId,
        Long userId,
        PaymentStatus status,
        BigDecimal paymentAmount,
        Instant timestamp
) {

    public static final String TYPE = "PAYMENT_COMPLETED";
}
