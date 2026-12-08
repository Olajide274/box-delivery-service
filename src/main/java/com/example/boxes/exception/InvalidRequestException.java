package com.example.boxes.exception;

import com.example.boxes.dto.FieldProblem;
import org.springframework.http.HttpStatus;

import java.util.List;

/** A request with one or more bad values. All problems are reported together (Question 22). */
public class InvalidRequestException extends ApiException {

    private final List<FieldProblem> errors;

    public InvalidRequestException(List<FieldProblem> errors) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", messageFor(errors.size()));
        this.errors = List.copyOf(errors);
    }

    public List<FieldProblem> getErrors() { return errors; }

    static String messageFor(int count) {
        return count == 1
                ? "The request has 1 problem. Fix it and try again."
                : "The request has " + count + " problems. Fix them all and try again.";
    }
}
