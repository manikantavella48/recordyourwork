package com.recordyourwork.common;

public class ConflictException extends RuntimeException {
    private final Object details;

    public ConflictException(String message) {
        super(message);
        this.details = null;
    }

    public ConflictException(String message, Object details) {
        super(message);
        this.details = details;
    }

    public Object getDetails() {
        return details;
    }
}
