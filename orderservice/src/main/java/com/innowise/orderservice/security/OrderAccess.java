package com.innowise.orderservice.security;

import com.innowise.orderservice.repository.OrderRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Ownership check for order endpoints, used in @PreAuthorize as @orderAccess.isOwner(#id, authentication).
 */
@Component("orderAccess")
public class OrderAccess {

    private final OrderRepository orderRepository;

    public OrderAccess(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    /**
     * True if the order belongs to the caller. An unknown (or deleted) order also returns true,
     * so the request reaches the service and gets a normal 404.
     */
    public boolean isOwner(Long orderId, Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof Jwt jwt)) {
            return false;
        }
        if (!orderRepository.existsById(orderId)) {
            return true;
        }
        return orderRepository.existsByIdAndUserId(orderId, CurrentUser.id(jwt));
    }
}
