package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

/** A client tried to book without having accepted the current liability waiver. */
public class WaiverRequiredException extends BoxManagerException {

    public WaiverRequiredException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
