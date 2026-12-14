package com.innowise.orderservice.dto;

import com.innowise.orderservice.entity.OrderStatus;

import java.time.LocalDate;
import java.util.List;

/**
 * Optional search criteria for GET /api/orders. The date range is inclusive on both ends.
 */
public record OrderFilter(
        LocalDate startDate,
        LocalDate endDate,
        List<OrderStatus> statuses
) {
}
