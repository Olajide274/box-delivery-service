package com.example.boxes.exception;

import org.springframework.http.HttpStatus;

/** Base class for errors we raise on purpose. Carries the status and the short code (Question 21). */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }

    public String getCode() { return code; }
}
