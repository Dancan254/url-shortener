package com.javaguy.urlshortener.analytics;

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
@Table(name = "click_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClickEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Owning short link. Stored as a plain id (not a @ManyToOne) on purpose: analytics stays
     * decoupled from the shortlink feature, and the database still enforces the FK (V3).
     */
    @Column(name = "short_link_id", nullable = false, updatable = false)
    private Long shortLinkId;

    @Column(name = "clicked_at", nullable = false, updatable = false)
    private Instant clickedAt;

    /** Request {@code Referer} header, when the client sent one. */
    @Column(name = "referrer")
    private String referrer;

    /** Request {@code User-Agent} header, when the client sent one. */
    @Column(name = "user_agent")
    private String userAgent;

    public ClickEvent(Long shortLinkId, Instant clickedAt, String referrer, String userAgent) {
        this.shortLinkId = shortLinkId;
        this.clickedAt = clickedAt;
        this.referrer = referrer;
        this.userAgent = userAgent;
    }
}
