package com.ringwatch.gateway.service;

public interface GatewayRateLimiterService {

    boolean tryAcquire(String callerKey);
}

