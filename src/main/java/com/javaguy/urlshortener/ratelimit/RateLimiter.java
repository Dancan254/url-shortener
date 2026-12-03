package com.javaguy.urlshortener.ratelimit;

import java.time.Duration;

/**
 * In-memory, per-client rate limiter. Implementations must be thread-safe; decisions are
 * advisory for a single request and never block the caller.
 */
public interface RateLimiter {

    /**
     * Attempts to acquire one permit for the given client key.
     *
     * @return allowed, or refused with the time until the next permit becomes available
     */
    Decision tryAcquire(String clientKey);

    /** Outcome of a {@link #tryAcquire(String)} call. */
    record Decision(boolean allowed, Duration retryAfter) {

        static Decision permit() {
            return new Decision(true, Duration.ZERO);
        }

        static Decision deny(Duration retryAfter) {
            return new Decision(false, retryAfter);
        }
    }
}
