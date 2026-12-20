package com.innowise.orderservice.dto;

import com.innowise.orderservice.client.UserProfile;
import com.innowise.orderservice.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Order with its items and the owner's profile from userservice. When userservice is unavailable
 * and the profile is not cached, user is null and userInfoAvailable is false.
 */
public record OrderResponse(
        Long id,
        Long userId,
        OrderStatus status,
        BigDecimal totalPrice,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<OrderItemResponse> items,
        UserProfile user,
        boolean userInfoAvailable
) {
}
