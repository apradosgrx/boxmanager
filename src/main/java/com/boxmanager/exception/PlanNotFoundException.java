package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class PlanNotFoundException extends BoxManagerException {

    public PlanNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
