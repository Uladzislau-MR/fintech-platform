package com.innowise.orderservice.exception;

public class OrderNotModifiableException extends RuntimeException {

    public OrderNotModifiableException(String message) {
        super(message);
    }
}
