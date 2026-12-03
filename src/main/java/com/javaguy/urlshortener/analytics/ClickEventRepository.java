package com.javaguy.urlshortener.analytics;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClickEventRepository extends JpaRepository<ClickEvent, Long> {

    long countByShortLinkId(long shortLinkId);

    long countByShortLinkIdAndClickedAtGreaterThanEqual(long shortLinkId, Instant clickedAt);

    Optional<ClickEvent> findTopByShortLinkIdOrderByClickedAtDesc(long shortLinkId);
}
