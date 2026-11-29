package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

public class MemberNotFoundException extends BoxManagerException {

    public MemberNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }
}
