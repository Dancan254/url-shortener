package com.javaguy.urlshortener.shortlink.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShortLinkRequest(

        @NotBlank(message = "url is required")
        @Size(max = 2048, message = "url must be at most 2048 characters")
        @HttpUrl
        String url,

        /** Optional time-to-live in seconds; omitted (or null) means the link never expires. */
        @Min(value = 1, message = "ttl must be a positive number of seconds")
        @Max(value = ShortLinkRequest.MAX_TTL_SECONDS, message = "ttl must be at most 31536000 seconds (365 days)")
        Long ttl
) {
    /** Upper bound: one year — a cap against accidental far-future expirations. */
    static final long MAX_TTL_SECONDS = 31_536_000L;
}
