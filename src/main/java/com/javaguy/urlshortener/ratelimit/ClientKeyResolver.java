package com.javaguy.urlshortener.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Derives the per-client rate-limit key from the request: the first hop of the configured
 * forwarded-for header when present (the app runs behind a proxy), otherwise the remote
 * address. Set {@code app.rate-limit.header} blank to always key on the remote address.
 */
@Component
public class ClientKeyResolver {

    private final String headerName;

    public ClientKeyResolver(RateLimitProperties properties) {
        this.headerName = properties.header();
    }

    public String resolve(HttpServletRequest request) {
        var forwarded = headerName.isBlank() ? null : request.getHeader(headerName);
        if (StringUtils.hasText(forwarded)) {
            var firstHopEnd = forwarded.indexOf(',');
            return (firstHopEnd >= 0 ? forwarded.substring(0, firstHopEnd) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }
}
