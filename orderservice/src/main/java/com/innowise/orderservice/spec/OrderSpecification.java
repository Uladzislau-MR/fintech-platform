package com.innowise.orderservice.spec;

import com.innowise.orderservice.entity.Order;
import com.innowise.orderservice.entity.OrderStatus;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.Collection;

/**
 * Building blocks for the dynamic order search. A null argument means "no filter".
 */
public final class OrderSpecification {

    private OrderSpecification() {
    }

    public static Specification<Order> belongsToUser(Long userId) {
        return (root, query, cb) -> userId == null ? null : cb.equal(root.get("userId"), userId);
    }

    public static Specification<Order> createdFrom(LocalDate startDate) {
        return (root, query, cb) -> startDate == null
                ? null
                : cb.greaterThanOrEqualTo(root.get("createdAt"), startDate.atStartOfDay());
    }

    /**
     * The end date is inclusive: the whole day counts.
     */
    public static Specification<Order> createdTo(LocalDate endDate) {
        return (root, query, cb) -> endDate == null
                ? null
                : cb.lessThan(root.get("createdAt"), endDate.plusDays(1).atStartOfDay());
    }

    public static Specification<Order> hasStatusIn(Collection<OrderStatus> statuses) {
        return (root, query, cb) -> statuses == null || statuses.isEmpty() ? null : root.get("status").in(statuses);
    }
}
