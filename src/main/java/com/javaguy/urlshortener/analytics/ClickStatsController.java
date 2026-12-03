package com.javaguy.urlshortener.analytics;

import com.javaguy.urlshortener.analytics.dto.ClickStatsResponse;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only click analytics. Not rate-limited: only link creation (POST) is throttled,
 * this endpoint only reads.
 */
@RestController
public class ClickStatsController {

    private final ClickStatsService service;

    public ClickStatsController(ClickStatsService service) {
        this.service = service;
    }

    @GetMapping("/api/short-links/{code}/stats")
    ClickStatsResponse stats(@PathVariable String code) {
        return ClickStatsResponse.from(service.getStats(code));
    }
}
