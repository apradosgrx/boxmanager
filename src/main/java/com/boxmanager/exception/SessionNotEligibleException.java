package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class SessionNotEligibleException extends BoxManagerException {

    public SessionNotEligibleException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
