package com.innowise.orderservice.event;

import com.innowise.orderservice.service.OrderPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Choreography saga: paymentservice publishes the payment result, orderservice reacts to it on its own.
 * If handling throws, the record is retried a few times (see KafkaConsumerConfig), then skipped and logged.
 */
@Component
@RequiredArgsConstructor
public class PaymentEventListener {

    private final OrderPaymentService orderPaymentService;

    @KafkaListener(topics = "${payment.events-topic}")
    public void onPaymentCompleted(PaymentCompletedEvent event) {
        orderPaymentService.applyPaymentResult(event);
    }
}
