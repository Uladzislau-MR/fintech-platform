package com.innowise.paymentservice.controller;

import com.innowise.paymentservice.document.PaymentStatus;
import com.innowise.paymentservice.dto.PaymentFilter;
import com.innowise.paymentservice.dto.PaymentRequest;
import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.dto.PaymentSummaryResponse;
import com.innowise.paymentservice.security.CurrentUser;
import com.innowise.paymentservice.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private static final String ADMIN = "hasRole('ADMIN')";
    private static final String USER_OR_ADMIN = "hasAnyRole('USER', 'ADMIN')";

    private final PaymentService paymentService;

    /**
     * 202 Accepted: the payment is saved as PENDING, the final status is decided in the background.
     */
    @PostMapping
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<PaymentResponse> createPayment(@AuthenticationPrincipal Jwt jwt,
                                                         @Valid @RequestBody PaymentRequest request) {
        PaymentResponse created = paymentService.createPayment(request, CurrentUser.id(jwt));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(created);
    }

    @GetMapping("/{id}")
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<PaymentResponse> getPayment(@PathVariable String id,
                                                      @AuthenticationPrincipal Jwt jwt,
                                                      Authentication authentication) {
        return ResponseEntity.ok(paymentService.getPayment(id, CurrentUser.id(jwt), CurrentUser.isAdmin(authentication)));
    }

    /**
     * An ADMIN may filter by any userId. For a USER the userId filter is always replaced with their own id.
     */
    @GetMapping
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<Page<PaymentResponse>> findPayments(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) Long userId,
            @PageableDefault(size = 20, sort = "timestamp", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        PaymentFilter filter = new PaymentFilter(userId, orderId, status);
        if (!CurrentUser.isAdmin(authentication)) {
            filter = filter.withUserId(CurrentUser.id(jwt));
        }
        return ResponseEntity.ok(paymentService.findPayments(filter, pageable));
    }

    /**
     * Sum of successful payments of a user in [from, to). A USER may only ask for their own summary.
     */
    @GetMapping("/users/{userId}/summary")
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<PaymentSummaryResponse> getUserSummary(
            @PathVariable Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        if (!CurrentUser.isAdmin(authentication) && !userId.equals(CurrentUser.id(jwt))) {
            throw new AccessDeniedException("Users can only see their own summary");
        }
        return ResponseEntity.ok(paymentService.getUserSummary(userId, from, to));
    }

    /**
     * Sum of successful payments of the whole platform in [from, to).
     */
    @GetMapping("/summary")
    @PreAuthorize(ADMIN)
    public ResponseEntity<PaymentSummaryResponse> getPlatformSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return ResponseEntity.ok(paymentService.getPlatformSummary(from, to));
    }
}
