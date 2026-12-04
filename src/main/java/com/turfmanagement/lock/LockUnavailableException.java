package com.turfmanagement.lock;

public class LockUnavailableException extends RuntimeException {
    public LockUnavailableException(String message) {
        super(message);
    }
}
