package com.innowise.paymentservice.service;

import com.innowise.paymentservice.client.RandomNumberClient;
import com.innowise.paymentservice.config.AsyncConfig;
import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.document.PaymentStatus;
import com.innowise.paymentservice.event.PaymentEventPublisher;
import com.innowise.paymentservice.mapper.PaymentMapper;
import com.innowise.paymentservice.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Second half of a payment, in the background: ask the "payment gateway", save the final status,
 * publish PAYMENT_COMPLETED. A separate bean, so that @Async works (a call inside the same class
 * would bypass the proxy and run synchronously).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentProcessingService {

    private final PaymentRepository paymentRepository;
    private final RandomNumberClient randomNumberClient;
    private final PaymentEventPublisher eventPublisher;
    private final PaymentMapper paymentMapper;

    @Async(AsyncConfig.PAYMENT_EXECUTOR)
    public void processAsync(String paymentId) {
        process(paymentId);
    }

    /**
     * Only PENDING payments are processed, so running it twice for the same payment changes nothing.
     */
    public void process(String paymentId) {
        Payment payment = paymentRepository.findById(paymentId).orElse(null);
        if (payment == null || payment.getStatus() != PaymentStatus.PENDING) {
            log.warn("Payment {} is missing or already processed, skipping", paymentId);
            return;
        }

        payment.setStatus(decideStatus(paymentId));
        Payment saved = paymentRepository.save(payment);
        eventPublisher.publish(paymentMapper.toCompletedEvent(saved));
    }

    /**
     * Even number -> SUCCESS, odd -> FAILED. If the gateway cannot be reached the payment fails too:
     * the user can simply try again.
     */
    private PaymentStatus decideStatus(String paymentId) {
        try {
            int number = randomNumberClient.nextNumber();
            return number % 2 == 0 ? PaymentStatus.SUCCESS : PaymentStatus.FAILED;
        } catch (RuntimeException e) {
            log.warn("Payment gateway call failed for payment {}: {}", paymentId, e.getMessage());
            return PaymentStatus.FAILED;
        }
    }
}
