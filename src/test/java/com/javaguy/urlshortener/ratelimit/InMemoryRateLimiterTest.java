package com.javaguy.urlshortener.ratelimit;

import java.time.Duration;
import java.time.Instant;

import com.javaguy.urlshortener.shared.config.MutableClock;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryRateLimiterTest {

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    private final MutableClock clock = new MutableClock(START);

    private final InMemoryRateLimiter limiter = new InMemoryRateLimiter(
            new RateLimitProperties(true, "X-Forwarded-For", 2, 2, Duration.ofMinutes(1)), clock);

    @Test
    void limits_each_client_key_independently() {
        drain("client-a", 2);
        assertThat(limiter.tryAcquire("client-a").allowed()).isFalse();

        assertThat(limiter.tryAcquire("client-b").allowed())
                .as("a different key has its own bucket").isTrue();
    }

    @Test
    void refused_decision_carries_retry_after() {
        drain("client-a", 2);

        var refused = limiter.tryAcquire("client-a");
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.retryAfter()).isPositive();
    }

    @Test
    void evicts_idle_buckets_once_threshold_is_exceeded() {
        var limiter = new InMemoryRateLimiter(
                new RateLimitProperties(true, "X-Forwarded-For", 2, 2, Duration.ofMinutes(1)), clock);

        for (int i = 0; i <= InMemoryRateLimiter.EVICTION_THRESHOLD; i++) {
            limiter.tryAcquire("client-" + i);
        }
        assertThat(limiter.bucketCount()).isEqualTo(InMemoryRateLimiter.EVICTION_THRESHOLD + 1);

        clock.advance(Duration.ofMinutes(3));

        limiter.tryAcquire("one-more");
        assertThat(limiter.bucketCount())
                .as("all idle buckets swept, only the new one remains")
                .isEqualTo(1);
    }

    private void drain(String key, int requests) {
        for (int i = 0; i < requests; i++) {
            assertThat(limiter.tryAcquire(key).allowed()).isTrue();
        }
    }
}
