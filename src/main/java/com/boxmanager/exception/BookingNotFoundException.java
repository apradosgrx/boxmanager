package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class BookingNotFoundException extends BoxManagerException {

    public BookingNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
