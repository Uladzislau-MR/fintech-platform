package com.innowise.paymentservice.exception;

/**
 * The order already has a payment that is in progress or succeeded: paying twice is not allowed.
 * After a FAILED payment a new attempt is allowed.
 */
public class PaymentAlreadyExistsException extends RuntimeException {

    public PaymentAlreadyExistsException(Long orderId) {
        super("Order " + orderId + " already has a pending or successful payment");
    }
}
