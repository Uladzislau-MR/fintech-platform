package com.innowise.authservice.exception;

import lombok.Getter;
import org.springframework.http.HttpStatusCode;

/**
 * Call to userservice failed: it rejected the request (4xx) or was unavailable.
 */
@Getter
public class UserServiceException extends RuntimeException {

    /**
     * Status returned by userservice, or null when it could not be reached.
     */
    private final HttpStatusCode upstreamStatus;

    public UserServiceException(String message, HttpStatusCode upstreamStatus, Throwable cause) {
        super(message, cause);
        this.upstreamStatus = upstreamStatus;
    }
}
