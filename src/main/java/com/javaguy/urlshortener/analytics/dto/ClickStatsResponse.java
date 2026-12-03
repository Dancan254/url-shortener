package com.javaguy.urlshortener.analytics.dto;

import java.time.Instant;

import com.javaguy.urlshortener.analytics.ClickStats;

public record ClickStatsResponse(String code, long totalClicks, Instant lastClickedAt, long clicksLast7Days) {

    public static ClickStatsResponse from(ClickStats stats) {
        return new ClickStatsResponse(stats.code(), stats.totalClicks(), stats.lastClickedAt(),
                stats.clicksLast7Days());
    }
}
