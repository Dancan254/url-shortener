package com.javaguy.urlshortener.analytics;

import java.time.Instant;

/** Aggregate view of the click events for one short link. */
public record ClickStats(String code, long totalClicks, Instant lastClickedAt, long clicksLast7Days) {
}
