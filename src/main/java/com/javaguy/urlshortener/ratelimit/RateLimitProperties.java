package com.javaguy.urlshortener.ratelimit;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration for the short-link creation rate limiter.
 *
 * <p>Defaults: enabled, client key from the first hop of the {@code X-Forwarded-For} header
 * (else the remote address), capacity 10 refilled with 10 tokens per minute — 10
 * creations/minute per client key, burst of 10.
 */
@Validated
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        /** Master switch; the filter passes every request through when false. */
        @DefaultValue("true") boolean enabled,

        /**
         * Request header holding the originating client address when behind a proxy;
         * the first hop is used. Blank means the remote address is always the client key.
         */
        @DefaultValue("X-Forwarded-For") @NotNull String header,

        /** Bucket size — the maximum number of creations a client can burst. */
        @DefaultValue("10") @Positive long capacity,

        /** Tokens added to the bucket per refill period. */
        @DefaultValue("10") @Positive long refillAmount,

        /** How often {@link #refillAmount()} tokens are added. */
        @DefaultValue("PT1M") @NotNull Duration refillPeriod) {
}
