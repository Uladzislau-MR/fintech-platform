package com.innowise.orderservice.dto;

import com.innowise.orderservice.entity.OrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Both fields are optional: null means "leave as is". Items can only be replaced while the order is CREATED.
 */
public record OrderUpdateRequest(
        OrderStatus status,

        @Size(min = 1)
        List<@Valid OrderItemRequest> items
) {
}
