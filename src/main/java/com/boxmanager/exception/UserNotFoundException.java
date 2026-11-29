package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

/** No staff user with the given id. HTTP 404. */
public class UserNotFoundException extends BoxManagerException {

    public UserNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
