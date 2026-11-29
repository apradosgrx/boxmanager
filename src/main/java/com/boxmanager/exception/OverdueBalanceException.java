package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class OverdueBalanceException extends BoxManagerException {

    public OverdueBalanceException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
