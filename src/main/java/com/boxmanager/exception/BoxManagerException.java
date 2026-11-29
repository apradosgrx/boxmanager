package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

/** Base type for all business errors. Each subclass carries the HTTP status the global handler returns. */
public abstract class BoxManagerException extends RuntimeException {

    private final HttpStatus status;

    protected BoxManagerException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
