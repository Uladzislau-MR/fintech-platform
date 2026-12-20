package com.innowise.orderservice.entity;

public enum OrderStatus {
    CREATED,
    PAID,
    /**
     * Set from the PAYMENT_COMPLETED event when the payment failed; the user may pay again.
     */
    PAYMENT_FAILED,
    SHIPPED,
    DELIVERED,
    CANCELLED
}
