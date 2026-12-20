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
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentService {

    /**
     * Range used when the caller gives no dates: the whole history.
     */
    static final Instant DEFAULT_FROM = Instant.EPOCH;
    static final Instant DEFAULT_TO = Instant.parse("9999-12-31T00:00:00Z");

    private static final List<PaymentStatus> ACTIVE_STATUSES = List.of(PaymentStatus.PENDING, PaymentStatus.SUCCESS);

    private final PaymentRepository paymentRepository;
    private final PaymentProcessingService processingService;
    private final PaymentMapper paymentMapper;
    private final Clock clock;

    /**
     * Saves the payment as PENDING and starts the processing in the background.
     * The user id comes from the JWT (passed by the controller), never from the request body.
     */
    public PaymentResponse createPayment(PaymentRequest request, Long userId) {
        if (paymentRepository.existsByOrderIdAndStatusIn(request.orderId(), ACTIVE_STATUSES)) {
            throw new PaymentAlreadyExistsException(request.orderId());
        }

        Payment payment = paymentMapper.toDocument(request);
        payment.setUserId(userId);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTimestamp(clock.instant());
        Payment saved = paymentRepository.save(payment);

        processingService.processAsync(saved.getId());
        return paymentMapper.toResponse(saved);
    }

    /**
     * A USER may only see their own payments; an ADMIN sees all.
     */
    public PaymentResponse getPayment(String id, Long requesterId, boolean admin) {
        Payment payment = paymentRepository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
        if (!admin && !payment.getUserId().equals(requesterId)) {
            throw new AccessDeniedException("Payment " + id + " belongs to another user");
        }
        return paymentMapper.toResponse(payment);
    }

    public Page<PaymentResponse> findPayments(PaymentFilter filter, Pageable pageable) {
        return paymentRepository.findByFilter(filter, pageable).map(paymentMapper::toResponse);
    }

    public PaymentSummaryResponse getUserSummary(Long userId, Instant from, Instant to) {
        Instant start = from == null ? DEFAULT_FROM : from;
        Instant end = to == null ? DEFAULT_TO : to;
        validateRange(start, end);
        BigDecimal total = paymentRepository.sumSuccessfulByUserId(userId, start, end);
        return new PaymentSummaryResponse(userId, start, end, zeroIfNull(total));
    }

    public PaymentSummaryResponse getPlatformSummary(Instant from, Instant to) {
        Instant start = from == null ? DEFAULT_FROM : from;
        Instant end = to == null ? DEFAULT_TO : to;
        validateRange(start, end);
        BigDecimal total = paymentRepository.sumSuccessful(start, end);
        return new PaymentSummaryResponse(null, start, end, zeroIfNull(total));
    }

    private static void validateRange(Instant from, Instant to) {
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be before 'to'");
        }
    }

    private static BigDecimal zeroIfNull(BigDecimal total) {
        return total == null ? BigDecimal.ZERO : total;
    }
}
