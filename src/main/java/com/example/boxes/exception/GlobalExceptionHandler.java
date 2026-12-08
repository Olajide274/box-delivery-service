package com.example.boxes.exception;

import com.example.boxes.dto.ErrorResponse;
import com.example.boxes.dto.FieldProblem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns every failure into the same JSON shape: status, code, message (plus errors for validation). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Pattern UNKNOWN_FIELD = Pattern.compile("Unrecognized property \"([^\"]+)\"");
    private static final Pattern FIELD_IN_PATH = Pattern.compile("\\[\"([^\"]+)\"\\]");

    /** Clear messages for values that are the wrong type (for example text where a number is needed). */
    private static final Map<String, String> TYPE_MESSAGES = Map.of(
            "batteryCapacity", "batteryCapacity must be a whole number from 0 to 100. Example: 80.",
            "weightLimit", "weightLimit must be a number between 1.00 and 500.00 with at most 2 decimal places. Example: 350.5.",
            "weight", "weight must be a number between 1.00 and 500.00 with at most 2 decimal places. Example: 12.5.");

    // ---- our own deliberate errors: 404, 409 and so on ----

    @ExceptionHandler(InvalidRequestException.class)
    ResponseEntity<ErrorResponse> invalidRequest(InvalidRequestException e) {
        return ResponseEntity.status(e.getStatus())
                .body(new ErrorResponse(e.getStatus().value(), e.getCode(), e.getMessage(), e.getErrors()));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> apiError(ApiException e) {
        return build(e.getStatus().value(), e.getCode(), e.getMessage());
    }

    // ---- bad input: 400 ----

    /** Value rules from the DTO annotations. Every problem is listed (Question 22). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException e) {
        List<FieldProblem> problems = e.getBindingResult().getFieldErrors().stream()
                .map(f -> new FieldProblem(f.getField(),
                        Objects.requireNonNullElse(f.getDefaultMessage(), "This value is not valid.")))
                .sorted(Comparator.comparing(FieldProblem::field).thenComparing(FieldProblem::message))
                .toList();
        return invalidRequest(new InvalidRequestException(problems));
    }

    /** The JSON itself could not be read: unknown field, wrong type, or broken JSON. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
        String detail = String.valueOf(e.getMostSpecificCause().getMessage());

        Matcher unknown = UNKNOWN_FIELD.matcher(detail);
        if (unknown.find()) {
            String field = unknown.group(1);
            String message = "state".equals(field)
                    ? "The field 'state' cannot be set by the client. The service controls the state of a box "
                            + "(a new box always starts as IDLE). Remove it and try again."
                    : "The field '" + field + "' is not allowed here. Remove it and try again.";
            return invalidRequest(new InvalidRequestException(List.of(new FieldProblem(field, message))));
        }

        // the last field named in Jackson's "reference chain" is the one with the wrong type
        Matcher path = FIELD_IN_PATH.matcher(detail);
        String lastField = null;
        while (path.find()) {
            lastField = path.group(1);
        }
        if (lastField != null && TYPE_MESSAGES.containsKey(lastField)) {
            return invalidRequest(new InvalidRequestException(
                    List.of(new FieldProblem(lastField, TYPE_MESSAGES.get(lastField)))));
        }

        return build(400, "MALFORMED_JSON",
                "The request body is missing, is not valid JSON, or has a value of the wrong type. "
                        + "Check the JSON and try again.");
    }

    /** For example ?size=abc. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> badParameter(MethodArgumentTypeMismatchException e) {
        String message = switch (e.getName()) {
            case "page" -> "page must be a whole number, 0 or higher. Example: ?page=0&size=20.";
            case "size" -> "size must be a whole number from 1 to 100. Example: ?page=0&size=20.";
            default -> "'" + e.getName() + "' has the wrong type. Check the value and try again.";
        };
        return invalidRequest(new InvalidRequestException(List.of(new FieldProblem(e.getName(), message))));
    }

    // ---- wrong URL, method or content type ----

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErrorResponse> unknownUrl(NoResourceFoundException e) {
        return build(404, "ENDPOINT_NOT_FOUND",
                "No endpoint exists at this address. Check the URL and try again.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorResponse> wrongMethod(HttpRequestMethodNotSupportedException e) {
        String allowed = e.getSupportedHttpMethods() == null ? "" : " Allowed: " + e.getSupportedHttpMethods() + ".";
        return build(405, "METHOD_NOT_ALLOWED",
                "The method " + e.getMethod() + " is not allowed on this endpoint." + allowed
                        + " Check the method and the URL.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorResponse> wrongContentType(HttpMediaTypeNotSupportedException e) {
        return build(415, "UNSUPPORTED_MEDIA_TYPE",
                "Send the request body as JSON, with the header Content-Type: application/json.");
    }

    // ---- the box is locked by another request (Question 35) ----

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ErrorResponse> boxBusy(PessimisticLockingFailureException e) {
        return build(409, "BOX_BUSY",
                "This box is being loaded by another request right now. Wait a moment and try again.");
    }

    // ---- anything else ----

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        // Spring's own web errors already know their status (for example a missing parameter): keep it
        if (e instanceof org.springframework.web.ErrorResponse framework) {
            return build(framework.getStatusCode().value(), "REQUEST_REJECTED",
                    "The request could not be processed. Check the URL, headers and body, then try again.");
        }
        log.error("Unexpected error", e);
        return build(500, "INTERNAL_ERROR",
                "Something went wrong on our side. Try again, and if it keeps happening, contact the service owner.");
    }

    private static ResponseEntity<ErrorResponse> build(int status, String code, String message) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, code, message));
    }
}
