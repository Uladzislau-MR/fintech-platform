package com.innowise.paymentservice.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/**
 * No userId here: the payment always belongs to the caller, the id is taken from the JWT.
 */
public record PaymentRequest(
        @NotNull
        @Positive
        Long orderId,

        @NotNull
        @Positive
        @Digits(integer = 10, fraction = 2)
        BigDecimal paymentAmount
) {
}
