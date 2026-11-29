package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

/** Input that breaks a model rule (e.g. a payment larger than the outstanding amount). HTTP 400. */
public class InvalidRequestException extends BoxManagerException {

    public InvalidRequestException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}
