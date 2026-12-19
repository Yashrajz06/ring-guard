package com.ringwatch.ingestion.service.impl;

import com.ringwatch.ingestion.config.IngestionProperties;
import com.ringwatch.ingestion.service.RateLimiterService;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lock-free CAS token-bucket rate limiter keyed by caller identity (spec §6.1, §12).
 */
@Service
public class TokenBucketRateLimiterService implements RateLimiterService {

    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final double refillTokensPerNano;
    private final double burstCapacity;
    private final ConcurrentHashMap<String, AtomicReference<BucketState>> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiterService(IngestionProperties properties) {
        this.refillTokensPerNano = properties.rateLimitPerSecond() / 1_000_000_000.0;
        this.burstCapacity = properties.rateLimitBurst();
    }

    @Override
    public boolean tryAcquire(String clientKey) {
        String key = (buckets.size() >= MAX_TRACKED_CLIENTS && !buckets.containsKey(clientKey))
                ? "__overflow__"
                : clientKey;

        long nowNanos = System.nanoTime();
        AtomicReference<BucketState> ref = buckets.computeIfAbsent(
                key, k -> new AtomicReference<>(new BucketState(burstCapacity, nowNanos)));

        while (true) {
            BucketState current = ref.get();
            long elapsed = Math.max(0L, nowNanos - current.lastRefillNanos());
            double replenished = Math.min(burstCapacity, current.tokens() + (elapsed * refillTokensPerNano));
            if (replenished < 1.0) {
                return false;
            }
            BucketState next = new BucketState(replenished - 1.0, nowNanos);
            if (ref.compareAndSet(current, next)) {
                return true;
            }
        }
    }

    private record BucketState(double tokens, long lastRefillNanos) {}
}

