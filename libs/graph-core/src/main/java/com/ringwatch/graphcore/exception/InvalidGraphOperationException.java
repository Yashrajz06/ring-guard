package com.ringwatch.graphcore.exception;

/**
 * Thrown when an invalid entity or edge operation is attempted on the fraud graph.
 */
public class InvalidGraphOperationException extends RuntimeException {

    public InvalidGraphOperationException(String message) {
        super(message);
    }
}

