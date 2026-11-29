package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class QuotaExceededException extends BoxManagerException {

    public QuotaExceededException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
