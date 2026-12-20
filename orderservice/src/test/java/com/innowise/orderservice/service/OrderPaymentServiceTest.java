package com.innowise.orderservice.service;

import com.innowise.orderservice.entity.Order;
import com.innowise.orderservice.entity.OrderStatus;
import com.innowise.orderservice.event.PaymentCompletedEvent;
import com.innowise.orderservice.event.PaymentCompletedEvent.PaymentResult;
import com.innowise.orderservice.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderPaymentServiceTest {

    private static final long ORDER_ID = 10L;
    private static final long USER_ID = 7L;

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private OrderPaymentService orderPaymentService;

    @Test
    void successfulPaymentOfFullAmountMarksOrderPaid() {
        Order order = order(OrderStatus.CREATED);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(event(USER_ID, PaymentResult.SUCCESS, "51.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void failedPaymentMarksOrderPaymentFailed() {
        Order order = order(OrderStatus.CREATED);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(event(USER_ID, PaymentResult.FAILED, "51.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAYMENT_FAILED);
    }

    @Test
    void retryAfterFailedPaymentCanPayOrder() {
        Order order = order(OrderStatus.PAYMENT_FAILED);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(event(USER_ID, PaymentResult.SUCCESS, "51.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void successfulPaymentOfWrongAmountDoesNotPayOrder() {
        Order order = order(OrderStatus.CREATED);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(event(USER_ID, PaymentResult.SUCCESS, "1.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAYMENT_FAILED);
    }

    @Test
    void eventWithOnlyOrderIdAndStatusIsAccepted() {
        Order order = order(OrderStatus.CREATED);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(
                new PaymentCompletedEvent(null, null, ORDER_ID, null, PaymentResult.SUCCESS, null, null));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void duplicateEventForPaidOrderChangesNothing() {
        Order order = order(OrderStatus.PAID);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(event(USER_ID, PaymentResult.FAILED, "51.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void paymentOfAnotherUserIsIgnored() {
        Order order = order(OrderStatus.CREATED);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        orderPaymentService.applyPaymentResult(event(99L, PaymentResult.SUCCESS, "51.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CREATED);
    }

    @Test
    void unknownOrderIsIgnored() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

        orderPaymentService.applyPaymentResult(event(USER_ID, PaymentResult.SUCCESS, "51.00"));

        verify(orderRepository).findById(ORDER_ID);
    }

    @Test
    void incompleteEventIsIgnored() {
        orderPaymentService.applyPaymentResult(
                new PaymentCompletedEvent("PAYMENT_COMPLETED", "p1", null, USER_ID, PaymentResult.SUCCESS,
                        BigDecimal.TEN, Instant.now()));
        orderPaymentService.applyPaymentResult(
                new PaymentCompletedEvent("PAYMENT_COMPLETED", "p1", ORDER_ID, USER_ID, null,
                        BigDecimal.TEN, Instant.now()));

        verify(orderRepository, never()).findById(any());
    }

    private static Order order(OrderStatus status) {
        Order order = new Order();
        order.setId(ORDER_ID);
        order.setUserId(USER_ID);
        order.setStatus(status);
        order.setTotalPrice(new BigDecimal("51.00"));
        return order;
    }

    private static PaymentCompletedEvent event(long userId, PaymentResult result, String amount) {
        return new PaymentCompletedEvent("PAYMENT_COMPLETED", "p1", ORDER_ID, userId, result,
                new BigDecimal(amount), Instant.now());
    }
}
