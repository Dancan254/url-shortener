package com.javaguy.urlshortener.ratelimit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Wires the rate-limit feature: binds {@code app.rate-limit.*} properties. */
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
class RateLimitConfiguration {
}
