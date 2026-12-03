package com.javaguy.urlshortener.analytics;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

/**
 * Persists click events from the redirect flow. Recording is deliberately best-effort: a failed
 * insert must never break a redirect, so failures are logged and swallowed — the event is lost
 * rather than the user request failing. See the tradeoff note in the README.
 */
@Service
public class ClickEventRecorder {

    private static final Logger log = LoggerFactory.getLogger(ClickEventRecorder.class);

    private final ClickEventRepository repository;
    private final Clock clock;

    public ClickEventRecorder(ClickEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Records a click event; never propagates failures, so the redirect flow is unaffected. */
    public void record(long shortLinkId, String referrer, String userAgent) {
        try {
            repository.save(new ClickEvent(shortLinkId, Instant.now(clock), referrer, userAgent));
        } catch (Exception ex) {
            log.error("Failed to record click event for short link {} — redirect still succeeds, event lost",
                    shortLinkId, ex);
        }
    }
}
