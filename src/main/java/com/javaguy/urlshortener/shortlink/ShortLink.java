package com.javaguy.urlshortener.shortlink;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "short_links")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShortLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(name = "original_url", nullable = false, length = 2048)
    private String originalUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Null means the link never expires. */
    @Column(name = "expires_at")
    private Instant expiresAt;

    public ShortLink(String code, String originalUrl) {
        this(code, originalUrl, Instant.now(), null);
    }

    public ShortLink(String code, String originalUrl, Instant expiresAt) {
        this(code, originalUrl, Instant.now(), expiresAt);
    }

    public ShortLink(String code, String originalUrl, Instant createdAt, Instant expiresAt) {
        this.code = code;
        this.originalUrl = originalUrl;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    /** Expired at the given instant; links without an expiry never are. */
    public boolean isExpired(Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
