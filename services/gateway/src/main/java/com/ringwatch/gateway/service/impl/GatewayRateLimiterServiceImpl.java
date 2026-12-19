package com.ringwatch.gateway.service.impl;

import com.ringwatch.gateway.config.GatewayProperties;
import com.ringwatch.gateway.service.GatewayRateLimiterService;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class GatewayRateLimiterServiceImpl implements GatewayRateLimiterService {

    private record BucketState(double tokens, long lastRefillNanos) {}

    private final GatewayProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, AtomicReference<BucketState>> buckets = new ConcurrentHashMap<>();

    public GatewayRateLimiterServiceImpl(GatewayProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public boolean tryAcquire(String callerKey) {
        String key = (callerKey == null || callerKey.isBlank()) ? "anonymous" : callerKey;
        long nowNanos = clock.instant().getEpochSecond() * 1_000_000_000L + clock.instant().getNano();
        int capacity = properties.rateLimitCapacity();
        double refillPerSec = properties.rateLimitRefillPerSecond();

        AtomicReference<BucketState> ref = buckets.computeIfAbsent(
                key,
                k -> new AtomicReference<>(new BucketState(capacity, nowNanos))
        );

        while (true) {
            BucketState prev = ref.get();
            long elapsedNanos = Math.max(0L, nowNanos - prev.lastRefillNanos());
            double refilled = Math.min(capacity, prev.tokens() + (elapsedNanos / 1_000_000_000.0) * refillPerSec);
            if (refilled < 1.0) {
                return false;
            }
            BucketState next = new BucketState(refilled - 1.0, nowNanos);
            if (ref.compareAndSet(prev, next)) {
                return true;
            }
        }
    }
}

