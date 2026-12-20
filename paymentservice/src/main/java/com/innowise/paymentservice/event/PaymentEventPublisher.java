package com.innowise.paymentservice.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class PaymentEventPublisher {

    private final KafkaTemplate<String, PaymentCompletedEvent> kafkaTemplate;
    private final String topic;
    private final Duration sendTimeout;

    public PaymentEventPublisher(KafkaTemplate<String, PaymentCompletedEvent> kafkaTemplate,
                                 @Value("${payment.events-topic}") String topic,
                                 @Value("${payment.events-send-timeout}") Duration sendTimeout) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.sendTimeout = sendTimeout;
    }

    /**
     * Key = order id: all events of one order go to the same partition, so they are read in order.
     * Waits for the broker to confirm, so a lost event is noticed (exception) instead of silently dropped.
     */
    public void publish(PaymentCompletedEvent event) {
        try {
            kafkaTemplate.send(topic, String.valueOf(event.orderId()), event)
                    .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
            log.info("Published {} for payment {} (order {}, status {})",
                    event.eventType(), event.paymentId(), event.orderId(), event.status());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing event for payment " + event.paymentId(), e);
        } catch (Exception e) {
            throw new IllegalStateException("Could not publish event for payment " + event.paymentId(), e);
        }
    }
}
