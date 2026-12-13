package com.example.floodmonitor.exception;

/** Wird zu 404 Not Found (siehe GlobalExceptionHandler). */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
