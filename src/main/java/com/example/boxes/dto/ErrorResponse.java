package com.example.boxes.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** Every error has status, code and message. Validation errors also list each problem in "errors". */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(int status, String code, String message, List<FieldProblem> errors) {

    public static ErrorResponse of(int status, String code, String message) {
        return new ErrorResponse(status, code, message, null);
    }
}
