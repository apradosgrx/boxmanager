package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class CoachNotFoundException extends BoxManagerException {

    public CoachNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
