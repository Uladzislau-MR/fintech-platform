package com.innowise.paymentservice.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Sum of successful payments with timestamp in [from, to). userId is null for the platform-wide summary.
 */
public record PaymentSummaryResponse(
        Long userId,
        Instant from,
        Instant to,
        BigDecimal totalAmount
) {
}
