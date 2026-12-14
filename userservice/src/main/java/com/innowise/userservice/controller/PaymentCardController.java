package com.innowise.userservice.controller;

import com.innowise.userservice.dto.PaymentCardDto;
import com.innowise.userservice.security.CurrentUser;
import com.innowise.userservice.service.PaymentCardService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * /users/me/cards works on the caller's own cards (owner id taken from the token);
 * /users/{userId}/cards is for ADMIN only; /cards/{cardId} is allowed to ADMIN and to the card's owner.
 */
@RestController
@RequestMapping("/api")
public class PaymentCardController {

    private static final String ADMIN = "hasRole('ADMIN')";
    private static final String USER_OR_ADMIN = "hasAnyRole('USER', 'ADMIN')";
    private static final String ADMIN_OR_CARD_OWNER = "hasRole('ADMIN') or @cardAccess.isOwner(#cardId, authentication)";

    private final PaymentCardService paymentCardService;

    public PaymentCardController(PaymentCardService paymentCardService) {
        this.paymentCardService = paymentCardService;
    }

    @PostMapping("/users/me/cards")
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<PaymentCardDto> createOwnPaymentCard(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody PaymentCardDto paymentCardDto
    ) {
        PaymentCardDto created = paymentCardService.createPaymentCard(CurrentUser.id(jwt), paymentCardDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/users/me/cards")
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<List<PaymentCardDto>> findOwnPaymentCards(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(paymentCardService.findPaymentCardByUserId(CurrentUser.id(jwt)));
    }

    @PostMapping("/users/{userId}/cards")
    @PreAuthorize(ADMIN)
    public ResponseEntity<PaymentCardDto> createPaymentCard(
            @PathVariable Long userId,
            @Valid @RequestBody PaymentCardDto paymentCardDto
    ) {
        PaymentCardDto created = paymentCardService.createPaymentCard(userId, paymentCardDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/users/{userId}/cards")
    @PreAuthorize(ADMIN)
    public ResponseEntity<List<PaymentCardDto>> findPaymentCardsByUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(paymentCardService.findPaymentCardByUserId(userId));
    }

    @GetMapping("/cards/{cardId}")
    @PreAuthorize(ADMIN_OR_CARD_OWNER)
    public ResponseEntity<PaymentCardDto> findPaymentCardById(@PathVariable Long cardId) {
        return ResponseEntity.ok(paymentCardService.findPaymentCardById(cardId));
    }

    @PutMapping("/cards/{cardId}")
    @PreAuthorize(ADMIN_OR_CARD_OWNER)
    public ResponseEntity<PaymentCardDto> updatePaymentCard(
            @PathVariable Long cardId,
            @Valid @RequestBody PaymentCardDto paymentCardDto
    ) {
        return ResponseEntity.ok(paymentCardService.updatePaymentCard(cardId, paymentCardDto));
    }

    @PatchMapping("/cards/{cardId}/activate")
    @PreAuthorize(ADMIN_OR_CARD_OWNER)
    public ResponseEntity<PaymentCardDto> activatePaymentCard(@PathVariable Long cardId) {
        return ResponseEntity.ok(paymentCardService.activatePaymentCard(cardId));
    }

    @PatchMapping("/cards/{cardId}/deactivate")
    @PreAuthorize(ADMIN_OR_CARD_OWNER)
    public ResponseEntity<PaymentCardDto> deactivatePaymentCard(@PathVariable Long cardId) {
        return ResponseEntity.ok(paymentCardService.deactivatePaymentCard(cardId));
    }

    @DeleteMapping("/cards/{cardId}")
    @PreAuthorize(ADMIN_OR_CARD_OWNER)
    public ResponseEntity<Void> deletePaymentCard(@PathVariable Long cardId) {
        paymentCardService.deleteCard(cardId);
        return ResponseEntity.noContent().build();
    }
}
