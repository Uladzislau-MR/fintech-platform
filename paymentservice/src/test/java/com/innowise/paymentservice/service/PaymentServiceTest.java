package com.innowise.paymentservice.service;

import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.document.PaymentStatus;
import com.innowise.paymentservice.dto.PaymentFilter;
import com.innowise.paymentservice.dto.PaymentRequest;
import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.dto.PaymentSummaryResponse;
import com.innowise.paymentservice.exception.PaymentAlreadyExistsException;
import com.innowise.paymentservice.exception.PaymentNotFoundException;
import com.innowise.paymentservice.mapper.PaymentMapper;
import com.innowise.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final long USER_ID = 7L;
    private static final long OTHER_USER_ID = 8L;
    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");
    private static final Instant FROM = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-02-01T00:00:00Z");

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentProcessingService processingService;

    private final PaymentMapper paymentMapper = Mappers.getMapper(PaymentMapper.class);

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(paymentRepository, processingService, paymentMapper,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ===== createPayment =====

    @Test
    void createPaymentSavesPendingPaymentOfCallerAndStartsProcessing() {
        when(paymentRepository.existsByOrderIdAndStatusIn(eq(5L), anyCollection())).thenReturn(false);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> {
            Payment payment = invocation.getArgument(0);
            payment.setId("p1");
            return payment;
        });

        PaymentResponse response = paymentService.createPayment(new PaymentRequest(5L, new BigDecimal("12.50")), USER_ID);

        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getOrderId()).isEqualTo(5L);
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(saved.getValue().getTimestamp()).isEqualTo(NOW);
        assertThat(saved.getValue().getPaymentAmount()).isEqualByComparingTo("12.50");
        verify(processingService).processAsync("p1");

        assertThat(response.id()).isEqualTo("p1");
        assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void createPaymentRejectsOrderWithActivePayment() {
        when(paymentRepository.existsByOrderIdAndStatusIn(5L, List.of(PaymentStatus.PENDING, PaymentStatus.SUCCESS)))
                .thenReturn(true);

        assertThatThrownBy(() -> paymentService.createPayment(new PaymentRequest(5L, BigDecimal.TEN), USER_ID))
                .isInstanceOf(PaymentAlreadyExistsException.class);
        verify(paymentRepository, never()).save(any());
        verifyNoInteractions(processingService);
    }

    // ===== getPayment =====

    @Test
    void ownerGetsPayment() {
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment("p1", USER_ID)));

        assertThat(paymentService.getPayment("p1", USER_ID, false).id()).isEqualTo("p1");
    }

    @Test
    void adminGetsForeignPayment() {
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment("p1", USER_ID)));

        assertThat(paymentService.getPayment("p1", 1L, true).userId()).isEqualTo(USER_ID);
    }

    @Test
    void userCannotGetForeignPayment() {
        when(paymentRepository.findById("p1")).thenReturn(Optional.of(payment("p1", USER_ID)));

        assertThatThrownBy(() -> paymentService.getPayment("p1", OTHER_USER_ID, false))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void missingPaymentThrowsNotFound() {
        when(paymentRepository.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getPayment("nope", USER_ID, true))
                .isInstanceOf(PaymentNotFoundException.class)
                .hasMessageContaining("nope");
    }

    // ===== findPayments =====

    @Test
    void findPaymentsPassesFilterToRepositoryAndMapsPage() {
        PaymentFilter filter = new PaymentFilter(USER_ID, 5L, PaymentStatus.SUCCESS);
        PageRequest pageable = PageRequest.of(0, 20);
        when(paymentRepository.findByFilter(filter, pageable))
                .thenReturn(new PageImpl<>(List.of(payment("p1", USER_ID)), pageable, 1));

        Page<PaymentResponse> page = paymentService.findPayments(filter, pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst().id()).isEqualTo("p1");
    }

    // ===== summaries =====

    @Test
    void userSummaryUsesGivenRange() {
        when(paymentRepository.sumSuccessfulByUserId(USER_ID, FROM, TO)).thenReturn(new BigDecimal("30.30"));

        PaymentSummaryResponse summary = paymentService.getUserSummary(USER_ID, FROM, TO);

        assertThat(summary.userId()).isEqualTo(USER_ID);
        assertThat(summary.totalAmount()).isEqualByComparingTo("30.30");
        assertThat(summary.from()).isEqualTo(FROM);
        assertThat(summary.to()).isEqualTo(TO);
    }

    @Test
    void userSummaryWithoutDatesCoversWholeHistoryAndZeroWhenEmpty() {
        when(paymentRepository.sumSuccessfulByUserId(USER_ID, PaymentService.DEFAULT_FROM, PaymentService.DEFAULT_TO))
                .thenReturn(null);

        PaymentSummaryResponse summary = paymentService.getUserSummary(USER_ID, null, null);

        assertThat(summary.totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.from()).isEqualTo(PaymentService.DEFAULT_FROM);
        assertThat(summary.to()).isEqualTo(PaymentService.DEFAULT_TO);
    }

    @Test
    void platformSummaryHasNoUser() {
        when(paymentRepository.sumSuccessful(FROM, TO)).thenReturn(new BigDecimal("100.00"));

        PaymentSummaryResponse summary = paymentService.getPlatformSummary(FROM, TO);

        assertThat(summary.userId()).isNull();
        assertThat(summary.totalAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    void platformSummaryWithOnlyFromAndNoPaymentsIsZero() {
        when(paymentRepository.sumSuccessful(FROM, PaymentService.DEFAULT_TO)).thenReturn(null);

        assertThat(paymentService.getPlatformSummary(FROM, null).totalAmount()).isEqualByComparingTo("0");
    }

    @Test
    void summaryRejectsInvertedOrEmptyRange() {
        assertThatThrownBy(() -> paymentService.getUserSummary(USER_ID, TO, FROM))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> paymentService.getPlatformSummary(FROM, FROM))
                .isInstanceOf(IllegalArgumentException.class);
        verify(paymentRepository, never()).sumSuccessfulByUserId(anyLong(), any(), any());
        verify(paymentRepository, never()).sumSuccessful(any(), any());
    }

    private static Payment payment(String id, long userId) {
        Payment payment = new Payment();
        payment.setId(id);
        payment.setUserId(userId);
        payment.setOrderId(5L);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setTimestamp(NOW);
        payment.setPaymentAmount(BigDecimal.TEN);
        return payment;
    }
}
