package com.innowise.authservice.exception;

/**
 * Token is well-formed and signed but cannot be used here (wrong type, unknown user).
 */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
