package com.boxmanager.exception;

import com.boxmanager.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Turns every error from a REST controller into {timestamp, status, error, message, path}.
 * Only applies to @RestController beans, so the web (HTML) controllers can have their own advice.
 * Stack traces are logged, never returned.
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Business errors: the exception already knows its HTTP status. */
    @ExceptionHandler(BoxManagerException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BoxManagerException ex, HttpServletRequest request) {
        log.error("{} on {} {}: {}", ex.getClass().getSimpleName(), request.getMethod(),
                request.getRequestURI(), ex.getMessage());
        return build(ex.getStatus(), ex.getMessage(), request.getRequestURI(), null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
                                                             HttpServletRequest request) {
        log.error("Data integrity violation on {}", request.getRequestURI(), ex);
        return build(HttpStatus.CONFLICT, "The change conflicts with existing data", request.getRequestURI(), null);
    }

    /** Anything unexpected: log the full stack trace, return a generic message. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred",
                request.getRequestURI(), null);
    }

    /** @Valid failed: list every field that failed, both in the message and in fieldErrors. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        String message = "Validation failed: " + fieldErrors.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue())
                .collect(Collectors.joining("; "));
        log.error("Validation failed on {}: {}", pathOf(request), fieldErrors);
        return new ResponseEntity<>(body(HttpStatus.BAD_REQUEST, message, pathOf(request), fieldErrors),
                HttpStatus.BAD_REQUEST);
    }

    /** All other Spring MVC errors (bad JSON, wrong type, 404, 405, ...) in the same format. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        log.error("{} on {}: {}", ex.getClass().getSimpleName(), pathOf(request), ex.getMessage());
        String message = switch (status) {
            case NOT_FOUND -> "No endpoint found for this path";
            case METHOD_NOT_ALLOWED -> "HTTP method not supported for this path";
            case BAD_REQUEST -> "Malformed request: check the JSON body, parameters and their types";
            default -> status.getReasonPhrase();
        };
        return new ResponseEntity<>(body(status, message, pathOf(request), null), headers, status);
    }

    private static ResponseEntity<ErrorResponse> build(HttpStatus status, String message, String path,
                                                       Map<String, String> fieldErrors) {
        return ResponseEntity.status(status).body(body(status, message, path, fieldErrors));
    }

    private static ErrorResponse body(HttpStatus status, String message, String path,
                                      Map<String, String> fieldErrors) {
        return new ErrorResponse(LocalDateTime.now(), status.value(), status.getReasonPhrase(), message, path,
                fieldErrors);
    }

    private static String pathOf(WebRequest request) {
        if (request instanceof ServletWebRequest servletRequest) {
            return servletRequest.getRequest().getRequestURI();
        }
        return request.getDescription(false);
    }
}
