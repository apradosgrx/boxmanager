package com.boxmanager.exception;

import org.springframework.http.HttpStatus;

/** A coach pay rule was created with a rate that is not positive. HTTP 400. */
public class InvalidPaymentRuleException extends BoxManagerException {

    public InvalidPaymentRuleException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}
