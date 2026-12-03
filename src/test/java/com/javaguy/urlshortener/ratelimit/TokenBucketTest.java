package com.javaguy.urlshortener.ratelimit;

import java.time.Duration;
import java.time.Instant;

import com.javaguy.urlshortener.shared.config.MutableClock;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenBucketTest {

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    private final MutableClock clock = new MutableClock(START);

    @Test
    void allows_exactly_capacity_requests_then_refuses() {
        var bucket = bucket(10, 10, Duration.ofMinutes(1));

        for (int i = 1; i <= 10; i++) {
            assertThat(bucket.tryConsume().allowed()).as("request %d of 10", i).isTrue();
        }

        var refused = bucket.tryConsume();
        assertThat(refused.allowed()).isFalse();
        // 10 tokens/min → one token refills every 6s
        assertThat(refused.retryAfter()).isBetween(Duration.ofSeconds(5), Duration.ofSeconds(7));
    }

    @Test
    void refills_continuously_over_time() {
        var bucket = bucket(10, 10, Duration.ofMinutes(1)); // 1 token per 6s
        drain(bucket, 10);

        clock.advance(Duration.ofSeconds(3));
        assertThat(bucket.tryConsume().allowed())
                .as("half a token refilled — not enough").isFalse();

        clock.advance(Duration.ofSeconds(3));
        assertThat(bucket.tryConsume().allowed())
                .as("a full token refilled after 6s").isTrue();
    }

    @Test
    void refill_never_exceeds_capacity() {
        var bucket = bucket(2, 2, Duration.ofMinutes(1));
        drain(bucket, 2);

        clock.advance(Duration.ofHours(1));

        drain(bucket, 2);
        assertThat(bucket.tryConsume().allowed()).isFalse();
    }

    @Test
    void refused_decision_reports_time_until_next_token() {
        var bucket = bucket(1, 1, Duration.ofMinutes(1));
        assertThat(bucket.tryConsume().allowed()).isTrue();

        var refused = bucket.tryConsume();
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.retryAfter()).isBetween(Duration.ofSeconds(59), Duration.ofSeconds(61));
    }

    @Test
    void clock_moving_backwards_grants_no_extra_tokens() {
        var bucket = bucket(1, 1, Duration.ofMinutes(1));
        assertThat(bucket.tryConsume().allowed()).isTrue();

        clock.advance(Duration.ofSeconds(30));
        assertThat(bucket.tryConsume().allowed())
                .as("half a token — refused").isFalse();

        clock.advance(Duration.ofSeconds(-60));
        assertThat(bucket.tryConsume().allowed())
                .as("clock went backwards — still refused, no crash").isFalse();
    }

    @Test
    void rejects_invalid_configuration() {
        assertThatThrownBy(() -> bucket(0, 10, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("capacity");
        assertThatThrownBy(() -> bucket(10, 0, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("refillAmount");
        assertThatThrownBy(() -> bucket(10, 10, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("refillPeriod");
    }

    private TokenBucket bucket(long capacity, long refillAmount, Duration refillPeriod) {
        return new TokenBucket(capacity, refillAmount, refillPeriod, clock);
    }

    private static void drain(TokenBucket bucket, int requests) {
        for (int i = 0; i < requests; i++) {
            assertThat(bucket.tryConsume().allowed()).as("drain request %d", i + 1).isTrue();
        }
    }
}
