package com.ringwatch.ingestion.service;

import com.ringwatch.ingestion.config.IngestionProperties;
import com.ringwatch.ingestion.service.impl.TokenBucketRateLimiterService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketRateLimiterServiceTest {

    @Test
    void enforcesBurstLimitPerClientKeyIndependently() {
        IngestionProperties props = new IngestionProperties(
                "test-secret-ringwatch-hmac-key-at-least-32-bytes",
                4096,
                10, // slow refill (10/sec)
                3,  // burst capacity = 3
                null,
                null
        );
        var limiter = new TokenBucketRateLimiterService(props);

        assertThat(limiter.tryAcquire("10.0.0.1")).isTrue();
        assertThat(limiter.tryAcquire("10.0.0.1")).isTrue();
        assertThat(limiter.tryAcquire("10.0.0.1")).isTrue();
        assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();

        // Separate caller still has full bucket
        assertThat(limiter.tryAcquire("10.0.0.2")).isTrue();
    }
}

