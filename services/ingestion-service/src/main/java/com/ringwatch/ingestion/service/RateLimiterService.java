package com.ringwatch.ingestion.service;

public interface RateLimiterService {

    boolean tryAcquire(String clientKey);
}

