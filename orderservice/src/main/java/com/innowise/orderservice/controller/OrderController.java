package com.innowise.orderservice.controller;

import com.innowise.orderservice.dto.OrderCreateRequest;
import com.innowise.orderservice.dto.OrderFilter;
import com.innowise.orderservice.dto.OrderResponse;
import com.innowise.orderservice.dto.OrderUpdateRequest;
import com.innowise.orderservice.entity.OrderStatus;
import com.innowise.orderservice.security.CurrentUser;
import com.innowise.orderservice.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private static final String ADMIN = "hasRole('ADMIN')";
    private static final String USER_OR_ADMIN = "hasAnyRole('USER', 'ADMIN')";
    private static final String ADMIN_OR_OWNER = "hasRole('ADMIN') or @orderAccess.isOwner(#id, authentication)";

    private final OrderService orderService;

    /**
     * The order is always created for the caller: the user id comes from the JWT, not from the request.
     */
    @PostMapping
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<OrderResponse> createOrder(@AuthenticationPrincipal Jwt jwt,
                                                     @Valid @RequestBody OrderCreateRequest request) {
        OrderResponse created = orderService.createOrder(request, CurrentUser.id(jwt));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}")
    @PreAuthorize(ADMIN_OR_OWNER)
    public ResponseEntity<OrderResponse> getOrder(@PathVariable Long id) {
        return ResponseEntity.ok(orderService.getOrder(id));
    }

    /**
     * ADMIN searches all orders; USER only his own (the filter by user id is added from the JWT).
     */
    @GetMapping
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<Page<OrderResponse>> findOrders(
            Authentication authentication,
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(name = "status", required = false) List<OrderStatus> statuses,
            Pageable pageable
    ) {
        Long userId = CurrentUser.isAdmin(authentication) ? null : CurrentUser.id(jwt);
        OrderFilter filter = new OrderFilter(startDate, endDate, statuses);
        return ResponseEntity.ok(orderService.findOrders(filter, userId, pageable));
    }

    @GetMapping("/user/{userId}")
    @PreAuthorize(ADMIN)
    public ResponseEntity<List<OrderResponse>> findOrdersByUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(orderService.findOrdersByUserId(userId));
    }

    @PutMapping("/{id}")
    @PreAuthorize(ADMIN)
    public ResponseEntity<OrderResponse> updateOrder(@PathVariable Long id,
                                                     @Valid @RequestBody OrderUpdateRequest request) {
        return ResponseEntity.ok(orderService.updateOrder(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(ADMIN_OR_OWNER)
    public ResponseEntity<Void> deleteOrder(@PathVariable Long id) {
        orderService.deleteOrder(id);
        return ResponseEntity.noContent().build();
    }
}
