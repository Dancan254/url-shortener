package com.javaguy.urlshortener.shortlink;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically hard-deletes expired links. Runs on the application's own scheduler only —
 * there is no external cron; cleanup happens solely while this app is running.
 */
@Component
public class ExpiredLinkCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredLinkCleanup.class);

    private final ShortLinkService service;

    public ExpiredLinkCleanup(ShortLinkService service) {
        this.service = service;
    }

    @Scheduled(fixedRateString = "${app.short-links.cleanup-interval-ms:3600000}")
    public void purgeExpiredLinks() {
        var removed = service.purgeExpired();
        if (removed > 0) {
            log.info("Purged {} expired short link(s)", removed);
        }
    }
}
