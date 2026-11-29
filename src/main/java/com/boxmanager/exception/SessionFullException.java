package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class SessionFullException extends BoxManagerException {

    public SessionFullException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
