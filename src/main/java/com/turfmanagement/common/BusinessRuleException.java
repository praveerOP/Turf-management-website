package com.turfmanagement.common;

/** The request is well-formed but breaks a business rule (outside opening hours, in the past...). */
public class BusinessRuleException extends RuntimeException {
    public BusinessRuleException(String message) {
        super(message);
    }
}
