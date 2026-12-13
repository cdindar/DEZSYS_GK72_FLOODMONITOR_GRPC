package com.example.floodmonitor.exception;

/** Wird zu 400 Bad Request (siehe GlobalExceptionHandler). */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
