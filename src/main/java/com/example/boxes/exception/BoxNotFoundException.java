package com.example.boxes.exception;

import org.springframework.http.HttpStatus;

public class BoxNotFoundException extends ApiException {

    public BoxNotFoundException(String txref) {
        super(HttpStatus.NOT_FOUND, "BOX_NOT_FOUND",
                "No box with txref '" + txref + "' was found. Check the txref and try again.");
    }
}
