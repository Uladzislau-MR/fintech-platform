package com.innowise.userservice.security;

import com.innowise.userservice.repository.PaymentCardRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Ownership check for card endpoints, used in @PreAuthorize as @cardAccess.isOwner(#cardId, authentication).
 */
@Component("cardAccess")
public class CardAccess {

    private final PaymentCardRepository paymentCardRepository;

    public CardAccess(PaymentCardRepository paymentCardRepository) {
        this.paymentCardRepository = paymentCardRepository;
    }

    /**
     * True if the card belongs to the caller. An unknown card id also returns true,
     * so the request reaches the service and gets a normal 404.
     */
    public boolean isOwner(Long cardId, Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof Jwt jwt)) {
            return false;
        }
        if (!paymentCardRepository.existsById(cardId)) {
            return true;
        }
        return paymentCardRepository.existsByIdAndUserId(cardId, CurrentUser.id(jwt));
    }
}
