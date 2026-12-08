package com.example.boxes.exception;

import org.springframework.http.HttpStatus;

/** The box itself cannot be loaded (wrong state or low battery), whatever the items are. */
public class BoxNotLoadableException extends ApiException {

    public BoxNotLoadableException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
