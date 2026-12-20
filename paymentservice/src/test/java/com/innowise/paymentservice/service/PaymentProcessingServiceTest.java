package com.innowise.paymentservice.service;

import com.innowise.paymentservice.client.RandomNumberClient;
import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.document.PaymentStatus;
import com.innowise.paymentservice.event.PaymentCompletedEvent;
import com.innowise.paymentservice.event.PaymentEventPublisher;
import com.innowise.paymentservice.mapper.PaymentMapper;
import com.innowise.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentProcessingServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private RandomNumberClient randomNumberClient;
    @Mock
    private PaymentEventPublisher eventPublisher;

    private final PaymentMapper paymentMapper = Mappers.getMapper(PaymentMapper.class);

    private PaymentProcessingService processingService;

    @BeforeEach
    void setUp() {
        processingService = new PaymentProcessingService(paymentRepository, randomNumberClient, eventPublisher,
                paymentMapper);
    }

    @Test
    void evenNumberMeansSuccessAndEventIsPublished() {
        Payment payment = pendingPayment();
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment));
        when(randomNumberClient.nextNumber()).thenReturn(42);
        when(paymentRepository.save(payment)).thenReturn(payment);

        processingService.process("p1");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        ArgumentCaptor<PaymentCompletedEvent> event = ArgumentCaptor.forClass(PaymentCompletedEvent.class);
        verify(eventPublisher).publish(event.capture());
        assertThat(event.getValue().eventType()).isEqualTo(PaymentCompletedEvent.TYPE);
        assertThat(event.getValue().paymentId()).isEqualTo("p1");
        assertThat(event.getValue().orderId()).isEqualTo(5L);
        assertThat(event.getValue().userId()).isEqualTo(7L);
        assertThat(event.getValue().status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(event.getValue().paymentAmount()).isEqualByComparingTo("12.50");
    }

    @Test
    void oddNumberMeansFailed() {
        Payment payment = pendingPayment();
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment));
        when(randomNumberClient.nextNumber()).thenReturn(7);
        when(paymentRepository.save(payment)).thenReturn(payment);

        processingService.processAsync("p1");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(eventPublisher).publish(any());
    }

    @Test
    void gatewayErrorMeansFailed() {
        Payment payment = pendingPayment();
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment));
        when(randomNumberClient.nextNumber()).thenThrow(new IllegalStateException("timeout"));
        when(paymentRepository.save(payment)).thenReturn(payment);

        processingService.process("p1");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(eventPublisher).publish(any());
    }

    @Test
    void alreadyProcessedPaymentIsSkipped() {
        Payment payment = pendingPayment();
        payment.setStatus(PaymentStatus.SUCCESS);
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment));

        processingService.process("p1");

        verifyNoInteractions(randomNumberClient, eventPublisher);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void missingPaymentIsSkipped() {
        when(paymentRepository.findById("p1")).thenReturn(Optional.empty());

        processingService.process("p1");

        verifyNoInteractions(randomNumberClient, eventPublisher);
    }

    private static Payment pendingPayment() {
        Payment payment = new Payment();
        payment.setId("p1");
        payment.setOrderId(5L);
        payment.setUserId(7L);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTimestamp(Instant.parse("2026-12-17T12:00:00Z"));
        payment.setPaymentAmount(new BigDecimal("12.50"));
        return payment;
    }
}
