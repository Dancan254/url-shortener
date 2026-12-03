package com.javaguy.urlshortener.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Token bucket: holds up to {@code capacity} tokens, refilled continuously at
 * {@code refillAmount} tokens per {@code refillPeriod}. One token is consumed per
 * short-link creation. Starts full, so a client can burst up to {@code capacity}
 * creations immediately.
 *
 * <p>All state is guarded by the bucket's monitor; callers may share one bucket across
 * threads. The clock is injectable so time behavior is deterministic in tests.
 */
final class TokenBucket {

    private final long capacity;
    private final double refillRatePerMilli;
    private final Clock clock;

    private double tokens;
    private Instant lastRefill;
    private Instant lastActivity;

    TokenBucket(long capacity, long refillAmount, Duration refillPeriod, Clock clock) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        if (refillAmount < 1) {
            throw new IllegalArgumentException("refillAmount must be at least 1");
        }
        if (refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("refillPeriod must be positive");
        }
        this.capacity = capacity;
        this.refillRatePerMilli = (double) refillAmount / refillPeriod.toMillis();
        this.clock = clock;
        this.tokens = capacity;
        this.lastRefill = clock.instant();
        this.lastActivity = lastRefill;
    }

    /** Consumes one token if available, otherwise reports how long until the next token. */
    synchronized RateLimiter.Decision tryConsume() {
        refill();
        if (tokens >= 1) {
            tokens -= 1;
            lastActivity = clock.instant();
            return RateLimiter.Decision.permit();
        }
        long waitMillis = (long) Math.ceil((1 - tokens) / refillRatePerMilli);
        return RateLimiter.Decision.deny(Duration.ofMillis(waitMillis));
    }

    /**
     * A bucket is idle once it has returned to full and stayed untouched for longer than the
     * timeout. Refills first, so untouched buckets still count as full after enough time.
     */
    synchronized boolean isIdle(Duration idleTimeout) {
        refill();
        return tokens >= capacity
                && Duration.between(lastActivity, clock.instant()).compareTo(idleTimeout) > 0;
    }

    private void refill() {
        var now = clock.instant();
        if (!now.isAfter(lastRefill)) {
            return; // same instant or clock moved backwards — no refill
        }
        long elapsedMillis = Duration.between(lastRefill, now).toMillis();
        tokens = Math.min(capacity, tokens + elapsedMillis * refillRatePerMilli);
        lastRefill = now;
    }
}
