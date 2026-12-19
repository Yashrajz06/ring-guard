package com.ringwatch.ingestion.exception;

public class IdempotencyMismatchException extends RuntimeException {

    public IdempotencyMismatchException(String message) {
        super(message);
    }
}

