package com.javaguy.urlshortener.analytics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;
import com.javaguy.urlshortener.shortlink.ShortLinkRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClickStatsService {

    /** Rolling window behind {@code clicksLast7Days}: events at or after {@code now - 7 days}. */
    static final Duration RECENT_WINDOW = Duration.ofDays(7);

    private final ShortLinkRepository shortLinkRepository;
    private final ClickEventRepository clickEventRepository;
    private final Clock clock;

    public ClickStatsService(ShortLinkRepository shortLinkRepository,
                             ClickEventRepository clickEventRepository,
                             Clock clock) {
        this.shortLinkRepository = shortLinkRepository;
        this.clickEventRepository = clickEventRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ClickStats getStats(String code) {
        var link = shortLinkRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("ShortLink", code));
        var linkId = link.getId();
        var windowStart = Instant.now(clock).minus(RECENT_WINDOW);
        var totalClicks = clickEventRepository.countByShortLinkId(linkId);
        var lastClickedAt = clickEventRepository.findTopByShortLinkIdOrderByClickedAtDesc(linkId)
                .map(ClickEvent::getClickedAt)
                .orElse(null);
        var clicksLast7Days = clickEventRepository.countByShortLinkIdAndClickedAtGreaterThanEqual(linkId, windowStart);
        return new ClickStats(code, totalClicks, lastClickedAt, clicksLast7Days);
    }
}
