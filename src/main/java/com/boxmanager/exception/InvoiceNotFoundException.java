package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class InvoiceNotFoundException extends BoxManagerException {

    public InvoiceNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
