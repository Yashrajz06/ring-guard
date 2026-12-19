package com.ringwatch.gateway.exception;

public class GatewayUpstreamException extends RuntimeException {

    public GatewayUpstreamException(String message, Throwable cause) {
        super(message, cause);
    }
}

