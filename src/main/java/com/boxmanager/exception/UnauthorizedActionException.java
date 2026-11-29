package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedActionException extends BoxManagerException {

    public UnauthorizedActionException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }
}
