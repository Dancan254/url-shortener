package com.javaguy.urlshortener.shortlink.dto;

import java.time.Instant;

import com.javaguy.urlshortener.shortlink.ShortLink;

public record ShortLinkResponse(String code, String shortUrl, String originalUrl, Instant createdAt,
                                Instant expiresAt) {

    public static ShortLinkResponse of(ShortLink link, String shortUrl) {
        return new ShortLinkResponse(link.getCode(), shortUrl, link.getOriginalUrl(),
                link.getCreatedAt(), link.getExpiresAt());
    }
}
