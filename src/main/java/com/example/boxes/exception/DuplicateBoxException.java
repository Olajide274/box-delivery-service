package com.example.boxes.exception;

import org.springframework.http.HttpStatus;

public class DuplicateBoxException extends ApiException {

    public DuplicateBoxException(String txref) {
        super(HttpStatus.CONFLICT, "DUPLICATE_TXREF",
                "A box with txref '" + txref + "' already exists. Check the txref you sent, or choose a different one.");
    }
}
