package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class SessionConflictException extends BoxManagerException {

    public SessionConflictException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
