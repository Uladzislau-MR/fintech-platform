package com.innowise.paymentservice.dto;

import com.innowise.paymentservice.document.PaymentStatus;

/**
 * Optional filters of GET /api/payments. For a USER the controller replaces userId with the id from the JWT.
 */
public record PaymentFilter(
        Long userId,
        Long orderId,
        PaymentStatus status
) {

    public PaymentFilter withUserId(Long newUserId) {
        return new PaymentFilter(newUserId, orderId, status);
    }
}
