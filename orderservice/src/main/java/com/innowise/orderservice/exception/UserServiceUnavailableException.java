package com.innowise.orderservice.exception;

/**
 * User profile could not be loaded (userservice down, circuit open, timeout, user not found).
 * Handled inside the order service: the order is returned without the profile.
 */
public class UserServiceUnavailableException extends RuntimeException {

    public UserServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
