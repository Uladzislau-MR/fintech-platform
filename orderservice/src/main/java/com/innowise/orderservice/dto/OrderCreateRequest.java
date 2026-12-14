package com.innowise.orderservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * There is no user id here: the order always belongs to the user from the JWT.
 */
public record OrderCreateRequest(
        @NotEmpty
        List<@Valid OrderItemRequest> items
) {
}
