package com.javaguy.urlshortener.ratelimit;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Component;

/**
 * {@link RateLimiter} backed by an in-memory {@code client key → TokenBucket} map.
 * Limits are therefore per running instance — there is no shared store (see README).
 * Buckets of idle clients are evicted once the map grows past a fixed threshold.
 */
@Component
public class InMemoryRateLimiter implements RateLimiter {

    /** Above this many tracked keys, idle buckets are swept on the next acquisition. */
    static final int EVICTION_THRESHOLD = 10_000;

    private final ConcurrentMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    private final RateLimitProperties properties;
    private final Clock clock;

    public InMemoryRateLimiter(RateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public Decision tryAcquire(String clientKey) {
        if (buckets.size() > EVICTION_THRESHOLD) {
            evictIdleBuckets();
        }
        var bucket = buckets.computeIfAbsent(clientKey, key -> new TokenBucket(
                properties.capacity(), properties.refillAmount(), properties.refillPeriod(), clock));
        return bucket.tryConsume();
    }

    /** Visible for tests. */
    int bucketCount() {
        return buckets.size();
    }

    private void evictIdleBuckets() {
        var idleTimeout = properties.refillPeriod().multipliedBy(2);
        buckets.entrySet().removeIf(entry -> entry.getValue().isIdle(idleTimeout));
    }
}
