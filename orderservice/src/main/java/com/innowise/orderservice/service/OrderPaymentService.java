package com.innowise.orderservice.service;

import com.innowise.orderservice.entity.Order;
import com.innowise.orderservice.entity.OrderStatus;
import com.innowise.orderservice.event.PaymentCompletedEvent;
import com.innowise.orderservice.event.PaymentCompletedEvent.PaymentResult;
import com.innowise.orderservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Updates the order status from the payment result.
 * Kafka may deliver the same event twice, so the handling is idempotent: an order that is already PAID
 * (or shipped, cancelled, ...) is not touched again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderPaymentService {

    /**
     * Only these orders are waiting for a payment result. PAYMENT_FAILED is here because the user may pay again.
     */
    private static final Set<OrderStatus> AWAITING_PAYMENT = Set.of(OrderStatus.CREATED, OrderStatus.PAYMENT_FAILED);

    private final OrderRepository orderRepository;

    @Transactional
    public void applyPaymentResult(PaymentCompletedEvent event) {
        if (event.orderId() == null || event.status() == null) {
            log.warn("Ignoring incomplete payment event {}", event);
            return;
        }

        Order order = orderRepository.findById(event.orderId()).orElse(null);
        if (order == null) {
            log.warn("Payment {} refers to unknown or deleted order {}, ignored", event.paymentId(), event.orderId());
            return;
        }
        // a user must not be able to mark someone else's order as paid
        // (paymentservice always sends userId; an event with only orderId and status is accepted too)
        if (event.userId() != null && !order.getUserId().equals(event.userId())) {
            log.warn("Payment {} of user {} does not belong to order {} of user {}, ignored",
                    event.paymentId(), event.userId(), order.getId(), order.getUserId());
            return;
        }
        if (!AWAITING_PAYMENT.contains(order.getStatus())) {
            log.info("Order {} is already {}, payment {} ignored", order.getId(), order.getStatus(), event.paymentId());
            return;
        }

        OrderStatus newStatus = resolveStatus(event, order);
        order.setStatus(newStatus);
        log.info("Order {} -> {} (payment {})", order.getId(), newStatus, event.paymentId());
    }

    /**
     * A successful payment of the wrong amount does not pay the order. Checked only if the event has an amount.
     */
    private static OrderStatus resolveStatus(PaymentCompletedEvent event, Order order) {
        if (event.status() != PaymentResult.SUCCESS) {
            return OrderStatus.PAYMENT_FAILED;
        }
        if (event.paymentAmount() != null && order.getTotalPrice().compareTo(event.paymentAmount()) != 0) {
            log.warn("Payment {} amount {} does not match order {} total {}",
                    event.paymentId(), event.paymentAmount(), order.getId(), order.getTotalPrice());
            return OrderStatus.PAYMENT_FAILED;
        }
        return OrderStatus.PAID;
    }
}
