package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class SessionNotFoundException extends BoxManagerException {

    public SessionNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
